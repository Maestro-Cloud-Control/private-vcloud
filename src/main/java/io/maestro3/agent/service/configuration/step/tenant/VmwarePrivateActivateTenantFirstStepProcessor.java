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

package io.maestro3.agent.service.configuration.step.tenant;

import com.google.common.cache.Cache;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.service.configuration.VmwareConfigurationWizardConstant;
import io.maestro3.agent.service.configuration.VmwareWizardItems;
import io.maestro3.agent.util.PrivateWizardUtils;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStep;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStepData;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateWizard;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkOptionItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkSelectItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@Service
public class VmwarePrivateActivateTenantFirstStepProcessor extends AbstractVmwareActivateTenantStepProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(VmwarePrivateActivateTenantFirstStepProcessor.class);

    private final IVmwareRegionRepository regionRepository;
    private final IVmWareTenantRepository tenantRepository;
    private final IVirtualizationService virtualizationService;
    private final Cache<String, Map<String, Object>> paramsCache;

    @Autowired
    public VmwarePrivateActivateTenantFirstStepProcessor(IVmwareRegionRepository regionRepository,
                                                         IVirtualizationService virtualizationService,
                                                         IVmWareTenantRepository tenantRepository,
                                                         Cache<String, Map<String, Object>> paramsCache) {
        this.virtualizationService = virtualizationService;
        this.paramsCache = paramsCache;
        this.regionRepository = regionRepository;
        this.tenantRepository = tenantRepository;
    }

    @Override
    public int getId() {
        return 1;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        List<VCloud> regions = regionRepository.findAllRegionsForCloud();
        SdkPrivateStepData.Builder builder = SdkPrivateStepData.builder();
        if (regions.size() == 0) {
            builder.withMessage(PrivateWizardUtils.messageWarningItem("regionMessage", "There are no activated regions on the selected private agent", "0"));
        } else {
            String regionName = null;
            try {
                if (wizard != null) {
                    Map<String, Object> regionConfigData = paramsCache.get(wizard.getId(), HashMap::new);
                    wizard = (SdkPrivateWizard) regionConfigData.get(VmwareConfigurationWizardConstant.WIZARD_CACHE_PARAM);
                    if (wizard != null) {
                        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
                        regionName = PrivateWizardUtils.getTextValue(secondStep, VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
                    }
                }
                Map<String, Object> wizardParams = paramsCache.get(currentWizardId, HashMap::new);
                wizardParams.put(VmwareConfigurationWizardConstant.WIZARD_CACHE_PARAM, wizard);
            } catch (ExecutionException e) {
                LOG.error("Cache error", e);
            }
            builder.withSelect(VmwareWizardItems.buildSelectRegions(regions, regionName))
                .withText(PrivateWizardUtils.textItem(VmwareConfigurationWizardConstant.TENANT_NAME, "Tenant name",
                    "Tenant name", "Name for tenant on private agent", "1",
                    VmwareConfigurationWizardConstant.REGION_TENANT_NAME_REGEX, VmwareConfigurationWizardConstant.REGION_TENANT_NAME_REGEX_ERROR));
        }
        return SdkPrivateStep.builder()
            .withTitle("Tenant setup")
            .withDescription("#wizard.vmware-manage-private-tenant-wizard.tenant.second-step.help")
            .withId(1)
            .withData(builder.build())
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
        SdkOptionItem regionItem = PrivateWizardUtils.getSelectedOptionItem(firstStep.getData().getSelect(), VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
        String regionData = regionItem.getValue();
        String[] regionDataParams = regionData.split(VmwareConfigurationWizardConstant.SEPARATOR);
        String regionName = regionDataParams[0];
        String regionId = regionDataParams[1];
        VCloud region = regionRepository.findByAliasInCloud(regionName);
        List<Organization> orgs = virtualizationService.getAvailableOrganizations(region);
        List<Organization> activatedOrgs = tenantRepository.findByRegionIdInCloud(regionId);
        orgs.removeIf(existingOrg -> activatedOrgs.stream().anyMatch(activatedOrg -> activatedOrg.getOrganizationName().equals(existingOrg.getOrganizationName())));
        if (orgs.isEmpty()) {
            throw new ReadableAgentException("There are no available organization to activate in the selected region");
        }
        secondStep.getData().addSelect(
            VmwareWizardItems.buildSelectOrganization(orgs),
            VmwareWizardItems.buildDescriberModeSelect(),
            VmwareWizardItems.buildEnableManagementSelectItem()
        );
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        String tenantName = PrivateWizardUtils.getTextValue(firstStep, VmwareConfigurationWizardConstant.TENANT_NAME);
        SdkSelectItem regionItem = PrivateWizardUtils.getSelectItem(firstStep, VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
        SdkOptionItem selectedRegion = PrivateWizardUtils.getSelectedOptionItem(regionItem.getOption());
        String regionData = selectedRegion.getValue();
        String[] regionDataParams = regionData.split(VmwareConfigurationWizardConstant.SEPARATOR);
        String regionName = regionDataParams[0];
        String regionId = regionDataParams[1];
        Organization existingTenant = tenantRepository.findByTenantAliasAndRegionIdInCloud(tenantName, regionId);
        if (existingTenant != null) {
            regionItem.setServerError(String.format("Tenant with alias %s already exists in region %s", tenantName, regionName));
            wizard.invalidate();
        }
    }
}
