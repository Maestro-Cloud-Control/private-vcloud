/*
 * Copyright 2023 Maestro Cloud Control LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package io.maestro3.agent.amqp.updater;

import io.maestro3.agent.amqp.IResourceUpdater;
import io.maestro3.agent.amqp.VMWareEvent;
import io.maestro3.agent.dao.IDiskRepository;
import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVDCRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.agent.scheduler.AbstractScheduler;
import io.maestro3.agent.service.IVirtualizationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class VDCUpdater extends AbstractScheduler implements IResourceUpdater {

    private HashSet<DescribeData> vdcUpdateQueue;

    private static final String ORGANIZATION_KEY_FORMAT = "%s::%s";
    private static final String VAPP_TEMPLATE_HREF_FORMAT = "%s/api/vdc/%s";

    private static final String VDC_TYPE = "vcloud:vdc";

    private IVmwareRegionRepository cloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVDCRepository vdcRepository;
    private IVAppRepository vAppRepository;
    private IDiskRepository diskRepository;
    private IVirtualizationService virtualizationService;

    private int retryCount;

    @Autowired
    public VDCUpdater(IVmwareRegionRepository cloudRepository, IVmWareTenantRepository organizationRepository,
                      IVAppRepository vAppRepository, IDiskRepository diskRepository,
                      IVirtualizationService virtualizationService, IVDCRepository vdcRepository,
                      @Value("${amqp.describer.retry.count}") int retryCount) {
        super(PrivateCloudType.VMWARE, true);
        this.cloudRepository = cloudRepository;
        this.organizationRepository = organizationRepository;
        this.vAppRepository = vAppRepository;
        this.diskRepository = diskRepository;
        this.virtualizationService = virtualizationService;
        this.vdcRepository = vdcRepository;
        this.retryCount = retryCount;
        this.vdcUpdateQueue = new HashSet<>();
    }

    @Override
    public List<String> getResourceTypes() {
        return Arrays.asList(VDC_TYPE);
    }

    @Override
    public void addToQueue(VMWareEvent event) {
        if (VDC_TYPE.equals(event.getEntityType())) {
            processIncomingEvent(event, vdcUpdateQueue, VAPP_TEMPLATE_HREF_FORMAT);
        }
    }

    private void processIncomingEvent(VMWareEvent event, Set<DescribeData> updateQueue, String hrefFormat) {
        String[] splittedEntityId = event.getEntityId().split(":");
        DescribeData describeData = new DescribeData(event.getEntityId(), event.getCloud(), event.getOrganization(),
            String.format(hrefFormat, event.getCloud(), splittedEntityId[splittedEntityId.length - 1]), 0);
        if (updateQueue.contains(describeData)) {
            return;
        }
        updateQueue.add(describeData);
    }

    @Override
    @Scheduled(cron = "${cron.update.amqp.vdc}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    @Override
    public void execute() {
        start("Beginning to update VDCs (AMQP)");
        if (vdcUpdateQueue.isEmpty()) {
            LOG.trace("There are no vdcs for update from AMQP");
            end("VDCs were updated (AMQP)");
            return;
        }
        Map<String, VCloud> clouds = cloudRepository.findAllRegionsForCloud().stream()
            .collect(Collectors.toMap(VCloud::getServer, Function.identity()));
        Map<String, Organization> organizations = organizationRepository.findAllInCloud().stream().collect(Collectors.toMap(org -> String.format(ORGANIZATION_KEY_FORMAT, org.getRegionId(), org.getOrganizationName()), Function.identity()));
        Map<String, VApp> vApps = vAppRepository.findAll().stream().collect(Collectors.toMap(VApp::getvAppId, Function.identity()));
        Map<String, Disk> disks = diskRepository.findAll().stream().collect(Collectors.toMap(Disk::getVmId, Function.identity()));

        Set<DescribeData> vdcsForUpdate = (Set<DescribeData>) vdcUpdateQueue.clone();
        for (DescribeData data : vdcsForUpdate) {
            try {
                if (data.getCounter() > retryCount) {
                    vdcUpdateQueue.remove(data);
                    continue;
                }
                VCloud cloud = clouds.get(data.getCloud());
                Organization organization = organizations.get(String.format(ORGANIZATION_KEY_FORMAT, cloud.getId(), data.getOrganization()));
                if (!organization.getTenantState().equals(TenantState.AVAILABLE)) {
                    data.increaseCounterByOne();
                    vdcUpdateQueue.add(data);
                    LOG.debug("Event postponed for resource {}, because organization {}  is not in available state.",
                        data.getHref(), organization.getOrganizationName());
                    continue;
                }
                VDC existingVDC = vdcRepository.findByUrlAndCloudId(data.getHref(), cloud.getId());
                VDC vdc = virtualizationService.describeVDC(cloud, organization, data.getHref());
                if (vdc == null) {
                    vdcRepository.delete(existingVDC);
                    vdcUpdateQueue.remove(data);
                    continue;
                }
                if (existingVDC != null) {
                    processVApps(clouds, vApps, organization, vdc);
                    vdc.setId(existingVDC.getId());
                    vdcUpdateQueue.remove(data);
                }
                vdcRepository.save(vdc);
            } catch (Exception ex) {
                data.increaseCounterByOne();
                vdcUpdateQueue.add(data);
                LOG.error("Failed to process VDC {} reason: {}", data.getHref(), ex.getMessage());
            }
        }

        for (VApp nonExistingVApp : vApps.values()) {
            vAppRepository.delete(nonExistingVApp);
        }
        for (Disk nonExistingDisk : disks.values()) {
            diskRepository.delete(nonExistingDisk);
        }
        end("VDCs were updated (AMQP)");
    }

    private void processVApps(Map<String, VCloud> clouds, Map<String, VApp> vApps, Organization organization, VDC vdc) {
        for (VDCResourceModel vAppModel : vdc.getvApps()) {
            try {
                VApp registeredVApp = vApps.get(vAppModel.getId());
                VApp vAppFromProvider = virtualizationService.describeVApp(clouds.get(organization.getRegionId()), organization, vAppModel.getUrl());
                if (!Objects.isNull(registeredVApp)) {
                    vAppFromProvider.setId(registeredVApp.getId());
                    vAppFromProvider.setOur(registeredVApp.isOur());
                    vAppFromProvider.setvAppTemplateId(registeredVApp.getvAppTemplateId());
                }
                vAppRepository.save(vAppFromProvider);
                vApps.remove(vAppModel.getId());
            } catch (Exception ex) {
                LOG.error("Failed to update vApp {} reason: {}", vAppModel.getId(), ex.getMessage());
            }
        }
    }

    @Override
    public String getScheduleTitle() {
        return "Updating VDCs (AMQP)";
    }
}
