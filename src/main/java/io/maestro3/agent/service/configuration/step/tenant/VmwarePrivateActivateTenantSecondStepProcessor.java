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

import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.OrganizationResourceModel;
import io.maestro3.agent.model.vdc.VDC;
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

@Service
public class VmwarePrivateActivateTenantSecondStepProcessor extends AbstractVmwareActivateTenantStepProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(VmwarePrivateActivateTenantSecondStepProcessor.class);

    private final IVmwareRegionRepository regionRepository;
    private final IVirtualizationService virtualizationService;

    @Autowired
    public VmwarePrivateActivateTenantSecondStepProcessor(IVmwareRegionRepository regionRepository,
                                                          IVirtualizationService virtualizationService) {
        this.virtualizationService = virtualizationService;
        this.regionRepository = regionRepository;
    }

    @Override
    public int getId() {
        return 2;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        return SdkPrivateStep.builder()
            .withTitle("Organization setup")
            .withDescription("#wizard.vmware-manage-private-tenant-wizard.tenant.third-step.help")
            .withId(2)
            .withData(SdkPrivateStepData.builder().build())
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
        SdkPrivateStep thirdStep = PrivateWizardUtils.getStepById(3, wizard.getStep());
        SdkOptionItem regionItem = PrivateWizardUtils.getSelectedOptionItem(firstStep.getData().getSelect(), VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
        String regionData = regionItem.getValue();
        String[] regionDataParams = regionData.split(VmwareConfigurationWizardConstant.SEPARATOR);
        String regionName = regionDataParams[0];
        VCloud region = regionRepository.findByAliasInCloud(regionName);
        SdkOptionItem orgItem = PrivateWizardUtils.getSelectedOptionItem(secondStep.getData().getSelect(), VmwareConfigurationWizardConstant.ORGANIZATION_SELECT_ITEM);
        String[] orgParams = orgItem.getValue().split(VmwareConfigurationWizardConstant.SEPARATOR);
        Organization organization = new Organization();
        organization.setOrganizationId(orgParams[1]);
        organization.setOrganizationHref(orgParams[0]);
        organization.setOrganizationName(orgItem.getTitle());
        virtualizationService.populateWithResources(region, organization);
        Map<String, VDC> vdcs = validateAndPrepareVdcs(region, organization);
        if (vdcs.isEmpty()){
            throw new ReadableAgentException("There ara no VDC that meets the required conditions. " +
                "At least one network and storage profile should be available.");
        }
        thirdStep.getData().setSelect(
                List.of(VmwareWizardItems.buildSelectVdc(vdcs))
        );
    }

    private Map<String, VDC> validateAndPrepareVdcs(VCloud region, Organization organization) {
        Map<String, VDC> vdcs = new HashMap<>();
        // TODO: 9/22/2022 Need to separate vdc select from nested resources to reduce request count.
        // Need to implement fieldsets or create another step
        for (OrganizationResourceModel vdcModel : organization.getVdcs()) {
            VDC vdc = virtualizationService.describeVDC(region, organization, vdcModel.getUrl());
            if (vdc.getNetworks().isEmpty() || vdc.getStorageProfiles().isEmpty()) {
                continue;
            }
            vdcs.put(vdcModel.getName(), vdc);
        }
        return vdcs;
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
        SdkSelectItem orgSelectNullable = PrivateWizardUtils.findItemNullable(secondStep.getData().getSelect(), VmwareConfigurationWizardConstant.ORGANIZATION_SELECT_ITEM,
            SdkSelectItem::getName);
        if (orgSelectNullable == null) {
            secondStep.getData().setMessage(List.of(PrivateWizardUtils.messageWarningItem("errorNoOrgs",
                "There are no available organization to activate in the selected region", "0")));
            wizard.invalidate();
        }
    }
}
