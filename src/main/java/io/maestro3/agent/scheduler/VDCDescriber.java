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

package io.maestro3.agent.scheduler;

import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVDCRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.RemoteServiceUnavailableException;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.OrganizationResourceModel;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.agent.service.IVirtualizationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class VDCDescriber extends AbstractScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(VDCDescriber.class);

    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVirtualizationService virtualizationService;
    private IVAppRepository vAppRepository;
    private IVDCRepository vdcRepository;

    @Autowired
    public VDCDescriber(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                        IVirtualizationService virtualizationService, IVAppRepository vAppRepository,
                        IVDCRepository vdcRepository) {
        super(PrivateCloudType.VMWARE, true);
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.virtualizationService = virtualizationService;
        this.vAppRepository = vAppRepository;
        this.vdcRepository = vdcRepository;
    }

    @Override
    public String getScheduleTitle() {
        return "Updating VDCs";
    }

    @Scheduled(cron = "${cron.update.vdc}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public void execute() {
        start("Beginning to update VDCs");
        Map<String, VCloud> clouds = vCloudRepository.findAllRegionsForCloud().stream().collect(Collectors.toMap(VCloud::getId, Function.identity()));
        Map<String, Map<String, VApp>> vApps = vAppRepository.findAll().stream()
            .filter(Objects::nonNull)
            .collect(Collectors.groupingBy(VApp::getOrganizationId,
                Collectors.toMap(vapp -> buildKey(vapp.getCloudId(), vapp.getvAppId()), Function.identity())));
        Map<String, Map<String, VDC>> vdcs = vdcRepository.findAll().stream()
            .filter(Objects::nonNull)
            .collect(Collectors.groupingBy(VDC::getOrganizationId,
                Collectors.toMap(vdc -> buildKey(vdc.getCloudId(), vdc.getUrl()), Function.identity())));
        List<Organization> organizations = organizationRepository.findAllInCloud().stream()
            .filter(organization -> {
                if (organization.isSkipHealthCheck() || organization.getTenantState().equals(TenantState.AVAILABLE)) {
                    return true;
                }
                LOG.debug("Organization {} skipped because it state is not AVAILABLE", organization.getOrganizationName());
                return false;
            })
            .collect(Collectors.toList());

        for (Organization organization : organizations) {
            try {
                virtualizationService.populateWithResources(clouds.get(organization.getRegionId()), organization);
                organizationRepository.save(organization);

                List<OrganizationResourceModel> vdcModels = organization.getVdcs();
                //TODO: think about replacing with iterator
                Map<String, VDC> orgVdcs = vdcs.getOrDefault(organization.getId(), Collections.emptyMap());
                Map<String, VApp> orgVApps = vApps.getOrDefault(organization.getId(), Collections.emptyMap());
                for (int i = 0; i < vdcModels.size(); ) {
                    OrganizationResourceModel vdcModel = vdcModels.get(i);
                    try {
                        VDC existingVDC = orgVdcs.remove(buildKey(organization.getRegionId(), vdcModel.getUrl()));
                        VDC vdc = virtualizationService.describeVDC(clouds.get(organization.getRegionId()), organization, vdcModel.getUrl());
                        if (vdc == null) {
                            vdcRepository.delete(existingVDC);
                            continue;
                        }
                        vdcs.remove(vdcModel.getUrl());
                        processVApps(clouds, orgVApps, organization, vdc);
                        if (existingVDC != null) {
                            vdc.setId(existingVDC.getId());
                        }
                        vdcRepository.save(vdc);
                        i += 1;
                    } catch (RemoteServiceUnavailableException ex) {
                        LOGGER.error("Failed to process VDC {} reason: {}", vdcModels.get(i).getUrl(), ex.getMessage());
                        vdcs.remove(vdcModel.getUrl());
                        i += 1;
                    } catch (Exception ex) {
                        LOGGER.error("Failed to process VDC {} reason: {}", vdcModels.get(i).getUrl(), ex.getMessage());
                        i += 1;
                    }
                }
                for (VApp nonExistingVApp : orgVApps.values()) {
                    vAppRepository.delete(nonExistingVApp);
                }
                for (VDC nonExistingVDC : orgVdcs.values()) {
                    vdcRepository.delete(nonExistingVDC);
                }
            } catch (Exception ex) {
                LOG.error("Failed to update state for organization {}", organization.getOrganizationName());
            }
        }
        end("VDCs were updated");
    }

    private void processVApps(Map<String, VCloud> clouds, Map<String, VApp> vApps, Organization organization, VDC vdc) {
        VCloud vCloud = clouds.get(organization.getRegionId());
        for (VDCResourceModel vAppModel : vdc.getvApps()) {
            try {
                VApp registeredVApp = vApps.get(buildKey(vCloud.getId(), vAppModel.getId()));
                VApp vAppFromProvider = virtualizationService.describeVApp(vCloud, organization, vAppModel.getUrl());
                if (!Objects.isNull(registeredVApp)) {
                    vAppFromProvider.setId(registeredVApp.getId());
                    vAppFromProvider.setvAppTemplateId(registeredVApp.getvAppTemplateId());
                    vAppFromProvider.setOur(registeredVApp.isOur());
                    vAppFromProvider.setGroupIdentifier(registeredVApp.getGroupIdentifier());
                }
                vAppRepository.save(vAppFromProvider);
                vApps.remove(buildKey(vCloud.getId(), vAppModel.getId()));
            } catch (RemoteServiceUnavailableException ex) {
                LOGGER.error("Failed to update vApp {} reason: {}", vAppModel.getId(), ex.getMessage());
                vApps.remove(buildKey(vCloud.getId(), vAppModel.getId()));
            } catch (Exception ex) {
                LOGGER.error("Failed to update vApp {} reason: {}", vAppModel.getId(), ex.getMessage());
            }
        }
    }

    private String buildKey(String region, String id) {
        return region + id;
    }
}
