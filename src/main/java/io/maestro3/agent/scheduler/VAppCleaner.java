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
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class VAppCleaner extends AbstractScheduler {

    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVAppRepository vAppRepository;
    private IVirtualizationService virtualizationService;

    @Autowired
    public VAppCleaner(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                       IVAppRepository vAppRepository, IVirtualizationService virtualizationService) {
        super(PrivateCloudType.VMWARE, true);
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.vAppRepository = vAppRepository;
        this.virtualizationService = virtualizationService;
    }

    @Scheduled(cron = "${cron.clean.vapp}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public void execute() {
        start("Beginning to clean VApps");
        Map<String, VCloud> clouds = vCloudRepository.findAllRegionsForCloud().stream().collect(Collectors.toMap(VCloud::getId, Function.identity()));
        Map<String, Organization> organizations = organizationRepository.findAllInCloud().stream().collect(Collectors.toMap(Organization::getId, Function.identity()));
        List<VApp> vApps = vAppRepository.findAll();
        for (VApp vApp : vApps) {
            if (vApp.getVms().isEmpty() && vApp.isOur()) {
                try {
                    Organization organization = organizations.get(vApp.getOrganizationId());
                    if (organization.getTenantState().equals(TenantState.AVAILABLE) || organization.isSkipHealthCheck()) {
                        virtualizationService.undeploy(clouds.get(vApp.getCloudId()), organization, vApp);
                    }else {
                        LOG.debug("VApp '{}' was skipped because organization is not in available state",  vApp.getName());
                    }
                } catch (Exception ex) {
                    LOG.error("Failed to undeploy app: {}", ex.getMessage());
                }
            }
        }
        end("VApps were cleaned");
    }

    @Override
    public String getScheduleTitle() {
        return "Cleaning VApps";
    }
}
