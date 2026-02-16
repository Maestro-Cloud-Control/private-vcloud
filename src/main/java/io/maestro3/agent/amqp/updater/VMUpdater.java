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
import io.maestro3.agent.cadf.ICadfAuditEventSender;
import io.maestro3.agent.dao.IInstanceRunRecordDao;
import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVAppTemplateRepository;
import io.maestro3.agent.dao.IVDCRepository;
import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.InstanceRunRecord;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.scheduler.AbstractScheduler;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.CadfUtils;
import io.maestro3.agent.util.VMWareEventTypeActionMapping;
import io.maestro3.agent.util.VmWareInstanceStatusMapper;
import io.maestro3.sdk.v3.model.audit.AuditEventGroupType;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import io.maestro3.cadf.ICadfAction;
import io.maestro3.cadf.model.CadfAttachment;
import io.maestro3.cadf.model.CadfAuditEvent;
import io.maestro3.cadf.model.CadfMeasurement;
import io.maestro3.cadf.model.CadfResource;
import io.maestro3.cadf.model.CadfTag;
import org.bson.types.ObjectId;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;


@Component
public class VMUpdater extends AbstractScheduler implements IResourceUpdater {

    private static final Logger LOGGER = LoggerFactory.getLogger(VMUpdater.class);

    private HashSet<DescribeData> vmUpdateQueue;
    private HashSet<DescribeData> vappUpdateQueue;

    private static final String ORGANIZATION_KEY_FORMAT = "%s::%s";
    private static final String VM_HREF_FORMAT = "%s/api/vApp/vm-%s";
    private static final String VAPP_HREF_FORMAT = "%s/api/vApp/vapp-%s";
    private static final int FIVE_MINUTES_IN_MILLIS = 300000;

    private static final String VAPP_TYPE = "vcloud:vapp";
    private static final String VM_TYPE = "vcloud:vm";

    private IVmwareRegionRepository cloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVAppRepository vAppRepository;
    private IVAppTemplateRepository vAppTemplateRepository;
    private IVMRepository vmRepository;
    private IVDCRepository vdcRepository;
    private IVirtualizationService virtualizationService;
    private ICadfAuditEventSender auditEventSender;
    private IInstanceRunRecordDao runRecordDao;

    private int retryCount;

    @Autowired
    public VMUpdater(IVmwareRegionRepository cloudRepository, IVmWareTenantRepository organizationRepository, IVAppRepository vAppRepository,
                     IVAppTemplateRepository vAppTemplateRepository, IVMRepository vmRepository, IInstanceRunRecordDao runRecordDao,
                     IVirtualizationService virtualizationService, ICadfAuditEventSender auditEventSender,
                     @Value("${amqp.describer.retry.count}") int retryCount, IVDCRepository vdcRepository) {
        super(PrivateCloudType.VMWARE, true);
        this.cloudRepository = cloudRepository;
        this.organizationRepository = organizationRepository;
        this.vAppRepository = vAppRepository;
        this.vAppTemplateRepository = vAppTemplateRepository;
        this.runRecordDao = runRecordDao;
        this.vmRepository = vmRepository;
        this.vdcRepository = vdcRepository;
        this.virtualizationService = virtualizationService;
        this.auditEventSender = auditEventSender;
        this.retryCount = retryCount;
        this.vmUpdateQueue = new HashSet<>();
        this.vappUpdateQueue = new HashSet<>();
    }

    @Override
    public List<String> getResourceTypes() {
        return Arrays.asList(VM_TYPE, VAPP_TYPE);
    }

    @Override
    public void addToQueue(VMWareEvent event) {
        switch (event.getEntityType()) {
            case VAPP_TYPE: {
                processIncomingEvent(event, vappUpdateQueue, VAPP_HREF_FORMAT);
                break;
            }
            case VM_TYPE: {
                processIncomingEvent(event, vmUpdateQueue, VM_HREF_FORMAT);
                break;
            }
            default:
                break;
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
    @Scheduled(cron = "${cron.update.amqp.vm}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public void execute() {
        start("Beginning to update VMs and VAPPs from AMQP");
        Map<String, VCloud> clouds = null;
        Map<String, Organization> organizations = null;
        if (vappUpdateQueue.isEmpty()) {
            LOG.trace("There are no vapps for update from AMQP");
        } else {
            clouds = cloudRepository.findAllRegionsForCloud().stream()
                .collect(Collectors.toMap(VCloud::getServer, Function.identity()));
            organizations = organizationRepository.findAllInCloud().stream().collect(Collectors.toMap(org -> String.format(ORGANIZATION_KEY_FORMAT, org.getRegionId(), org.getOrganizationName()), Function.identity()));
            Set<DescribeData> vAppsForProcess = (Set<DescribeData>) vappUpdateQueue.clone();
            for (DescribeData data : vAppsForProcess) {
                try {
                    if (data.getCounter() > retryCount) {
                        vappUpdateQueue.remove(data);
                        continue;
                    }
                    VCloud cloud = clouds.get(data.getCloud());
                    Organization organization = organizations.get(String.format(ORGANIZATION_KEY_FORMAT, cloud.getId(), data.getOrganization()));
                    if (!organization.getTenantState().equals(TenantState.AVAILABLE)) {
                        data.increaseCounterByOne();
                        vappUpdateQueue.add(data);
                        LOG.debug("Event postponed for resource {}, because organization {}  is not in available state.",
                            data.getHref(), organization.getOrganizationName());
                        continue;
                    }
                    VApp registeredVApp = vAppRepository.findByOrganizationIdAndCloudIdAndUrl(organization.getId(), organization.getRegionId(), data.getHref());

                    VApp vAppFromProvider = describeNullable(() -> virtualizationService.describeVApp(cloud, organization, data.getHref()));
                    if (Objects.nonNull(registeredVApp) && Objects.isNull(vAppFromProvider)) {
                        vAppRepository.delete(registeredVApp);
                        vappUpdateQueue.remove(data);
                        continue;
                    }
                    if (!Objects.isNull(registeredVApp)) {
                        vAppFromProvider.setId(registeredVApp.getId());
                        vAppFromProvider.setvAppTemplateId(registeredVApp.getvAppTemplateId());
                        vAppFromProvider.setOur(registeredVApp.isOur());
                    }
                    vAppRepository.save(vAppFromProvider);
                    vappUpdateQueue.remove(data);
                } catch (Exception ex) {
                    data.increaseCounterByOne();
                    vappUpdateQueue.add(data);
                    LOGGER.error("Failed to update vApp {} reason: {}", data.getId(), ex.getMessage());
                }
            }
        }

        if (vmUpdateQueue.isEmpty()) {
            LOG.trace("There are no instances for update from AMQP");
        } else {
            clouds = clouds == null
                ? cloudRepository.findAllRegionsForCloud().stream()
                .collect(Collectors.toMap(VCloud::getServer, Function.identity()))
                : clouds;
            organizations = organizations == null
                ? organizationRepository.findAllInCloud().stream().collect(Collectors.toMap(org -> String.format(ORGANIZATION_KEY_FORMAT, org.getRegionId(), org.getOrganizationName()), Function.identity()))
                : organizations;
            Map<String, VApp> vAppsByVMs = new HashMap<>();
            vAppRepository.findAll().forEach(vApp -> vApp.getVms().forEach(vm -> vAppsByVMs.put(vm.getUrl(), vApp)));
            Map<String, VAppTemplate> templateMap = vAppTemplateRepository.findAll().stream().collect(Collectors.toMap(VAppTemplate::getId, Function.identity()));
            Set<DescribeData> vmsForProcess = (Set<DescribeData>) vmUpdateQueue.clone();
            for (DescribeData data : vmsForProcess) {
                try {
                    if (data.getCounter() > retryCount) {
                        vmUpdateQueue.remove(data);
                        continue;
                    }
                    VCloud cloud = clouds.get(data.getCloud());
                    Organization organization = organizations.get(String.format(ORGANIZATION_KEY_FORMAT, cloud.getId(), data.getOrganization()));
                    VApp vApp = vAppsByVMs.get(data.getHref());
                    VDC vdc = null;
                    if (vApp != null) {
                        vdc = vdcRepository.findByVApp(vApp.getUrl());
                    }
                    VDC entityVdc = vdc;
                    VM vmFromProvider = describeNullable(() -> virtualizationService.describe(cloud, organization, vApp,
                        entityVdc, data.getHref()));
                    VM vmFromRepository = vmRepository.findByUrl(data.getHref());
                    if (Objects.isNull(vmFromRepository) && Objects.isNull(vmFromProvider)) {
                        //possible when vm is not created
                        data.increaseCounterByOne();
                        vmUpdateQueue.add(data);
                        continue;
                    }
                    if (Objects.isNull(vmFromRepository)) {
                        if (vApp != null && vApp.isOur()
                            && vApp.getDateCreated().getTime() + FIVE_MINUTES_IN_MILLIS > System.currentTimeMillis()
                            && vmFromProvider.getStatus() == SdkInstanceState.STOPPED) {
                            //possible when vm is in creating state
                            data.increaseCounterByOne();
                            vmUpdateQueue.add(data);
                            continue;
                        }
                        vmFromProvider.setUpdatedDate(new Date());
                        if (vApp != null && vApp.isOur()
                            && vmFromProvider.getStatus() == SdkInstanceState.RUNNING) {
                            runRecordDao.save(new InstanceRunRecord(organization.getRegionId(), organization.getId(),
                                vApp.getvAppTemplateId(), System.currentTimeMillis() - vApp.getDateCreated().getTime()));
                            vmFromProvider.setInstanceRunSuccess(true);
                        }
                        if (vApp != null) {
                            vmRepository.save(vmFromProvider);
                            generateAuditEventInternally(cloud, organization, vmFromProvider, null, templateMap.get(vApp.getvAppTemplateId()), vApp);
                            vmUpdateQueue.remove(data);
                        }
                        continue;
                    }
                    if (Objects.isNull(vmFromProvider)) {
                        vmRepository.delete(vmFromRepository);
                        generateAuditEventInternally(cloud, organization, null, vmFromRepository, templateMap.get(vApp != null
                            ? vApp.getvAppTemplateId()
                            : null), vApp);
                        if (vApp != null) {
                            vApp.getVms().removeIf(vmModel -> data.getHref().equals(vmModel.getUrl()));
                            vAppRepository.save(vApp);
                        }
                        vmUpdateQueue.remove(data);
                        continue;
                    }
                    if (vmFromRepository.isWaitingOperationEnd() && VmWareInstanceStatusMapper.isPossibleState(vmFromProvider.getStatus(), vmFromRepository.getStatus())
                        || !vmFromRepository.isWaitingOperationEnd() && !vmFromRepository.equals(vmFromProvider)) {
                        vmFromProvider.setInstanceRunSuccess(vmFromRepository.isInstanceRunSuccess());
                        if (vmFromRepository.isOur() && !vmFromRepository.isInstanceRunSuccess()
                            && vmFromProvider.getStatus() == SdkInstanceState.RUNNING && vApp != null) {
                            runRecordDao.save(new InstanceRunRecord(organization.getRegionId(), organization.getId(),
                                vApp.getvAppTemplateId(), System.currentTimeMillis() - vmFromRepository.getStartTime()));
                            vmFromProvider.setInstanceRunSuccess(true);
                        }
                        vmFromProvider.setId(vmFromRepository.getId());
                        vmFromProvider.setUpdatedDate(new Date());
                        vmRepository.updateFromProvider(
                            vmFromRepository.getVmId(),
                            vmFromProvider.getStatus(),
                            vmFromProvider.getIpAddress(),
                            vmFromProvider.getCpu(),
                            vmFromProvider.getMemory(),
                            vmFromProvider.getAttachedDisks(),
                            new Date(),
                            vmFromProvider.isInstanceRunSuccess()
                        );
                        if (vApp != null) {
                            generateAuditEventInternally(cloud, organization, vmFromProvider, vmFromRepository, templateMap.get(vApp.getvAppTemplateId()), vApp);
                        }
                        vmUpdateQueue.remove(data);
                    }
                    vmUpdateQueue.remove(data);
                } catch (Exception ex) {
                    data.increaseCounterByOne();
                    vmUpdateQueue.add(data);
                    LOGGER.error("Failed to process VM {} reason: {}", data.getId(), ex.getMessage());
                }
            }
        }
        end("VMs and VAPPs from AMQP update finished");

    }

    private <T> T describeNullable(Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (ReadableAgentException ex) {
            LOG.warn("Failed to execute entity", ex);
            return null;
        }
    }

    private void generateAuditEventInternally(VCloud region,
                                              Organization tenant,
                                              VM vmFromProvider,
                                              VM vmFromRepository,
                                              VAppTemplate template,
                                              VApp vApp) {
        if (vmFromProvider == null && vmFromRepository == null) {
            throw new IllegalArgumentException("VmFromProvider and VmFromRepository are null, at least one of them must be present");
        }

        ICadfAction action = VMWareEventTypeActionMapping.getActionByStateAndPreviousState(
            vmFromProvider != null ? vmFromProvider.getStatus() : null,
            vmFromRepository != null ? vmFromRepository.getStatus() : null);
        if (Objects.isNull(action)) {
            return;
        }

        Date date = DateTime.now().withZone(DateTimeZone.UTC).toDate();

        String actionId = new ObjectId().toHexString();
        CadfResource target = CadfUtils.createInstanceTarget(vmFromProvider != null ? vmFromProvider.getVmId() : vmFromRepository.getVmId());
        List<CadfTag> tags = CadfUtils.prepareCadfTags(vmFromProvider != null ? vmFromProvider : vmFromRepository);

        List<CadfMeasurement> measurements = CadfUtils.resolveInstanceMeasurements(vmFromProvider == null ? vmFromRepository : vmFromProvider);
        List<CadfAttachment> attachments = CadfUtils.resolveInstanceAttachments(action,
            region, tenant, vmFromProvider, vmFromRepository, template, vApp);
        CadfAuditEvent auditEvent = CadfUtils.generateCadfAuditEvent(
            action, date, actionId, target, measurements, attachments, tags);

        auditEventSender.sendCadfAuditEvent(auditEvent, Arrays.asList(AuditEventGroupType.BILLING_AUDIT, AuditEventGroupType.INSTANCE_DATA, AuditEventGroupType.NATIVE_AUDIT));
    }

    @Override
    public String getScheduleTitle() {
        return "Updating VM resources (AMQP)";
    }
}
