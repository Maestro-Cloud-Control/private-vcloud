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
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.template.VAppTemplate;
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

import java.util.Collections;
import java.util.List;

@Service
public class VmwarePrivateActivateTenantThirdStepProcessor extends AbstractVmwareActivateTenantStepProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(VmwarePrivateActivateTenantThirdStepProcessor.class);
    private final IVmwareRegionRepository regionRepository;
    private final IVirtualizationService virtualizationService;

    @Autowired
    public VmwarePrivateActivateTenantThirdStepProcessor(IVmwareRegionRepository regionRepository,
                                                         IVirtualizationService virtualizationService) {
        this.regionRepository = regionRepository;
        this.virtualizationService = virtualizationService;
    }

    @Override
    public int getId() {
        return 3;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        return SdkPrivateStep.builder()
            .withTitle("Tenant default parameters")
            .withDescription("#wizard.vmware-manage-private-tenant-wizard.tenant.forth-step.help")
            .withId(3)
            .withData(SdkPrivateStepData.builder().build())
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
        SdkPrivateStep forthStep = PrivateWizardUtils.getStepById(4, wizard.getStep());
        SdkOptionItem regionItem = PrivateWizardUtils.getSelectedOptionItem(firstStep.getData().getSelect(), VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
        String regionData = regionItem.getValue();
        String[] regionDataParams = regionData.split(VmwareConfigurationWizardConstant.SEPARATOR);
        String regionName = regionDataParams[0];
        VCloud region = regionRepository.findByAliasInCloud(regionName);
        SdkOptionItem orgItem = PrivateWizardUtils.getSelectedOptionItem(secondStep.getData().getSelect(), VmwareConfigurationWizardConstant.ORGANIZATION_SELECT_ITEM);
        String[] orgParams = orgItem.getValue().split(VmwareConfigurationWizardConstant.SEPARATOR);
        List<VAppTemplate> templates = virtualizationService.getAvailableTemplatesForOrganization(region, orgParams[1]);
        forthStep.getData().setTable(Collections.singletonList(VmwareWizardItems.buildImagesTable(templates)));
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep thirdStep = PrivateWizardUtils.getStepById(3, wizard.getStep());
        SdkSelectItem vdcItem = PrivateWizardUtils.findItemNullable(thirdStep.getData().getSelect(),
            VmwareConfigurationWizardConstant.VDC_SELECT_ITEM, SdkSelectItem::getName);
        if (vdcItem == null) {
            wizard.invalidate();
        }
    }
}
