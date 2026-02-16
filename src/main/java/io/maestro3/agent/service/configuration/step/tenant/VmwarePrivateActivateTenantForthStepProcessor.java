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
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.service.configuration.VmwareConfigurationWizardConstant;
import io.maestro3.agent.util.PrivateWizardUtils;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStep;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStepData;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateWizard;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkOptionItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableRowItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class VmwarePrivateActivateTenantForthStepProcessor extends AbstractVmwareActivateTenantStepProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(VmwarePrivateActivateTenantForthStepProcessor.class);
    private final IVmwareRegionRepository regionRepository;
    private final IVirtualizationService virtualizationService;

    @Autowired
    public VmwarePrivateActivateTenantForthStepProcessor(IVmwareRegionRepository regionRepository,
                                                         IVirtualizationService virtualizationService) {
        this.regionRepository = regionRepository;
        this.virtualizationService = virtualizationService;
    }

    @Override
    public int getId() {
        return 4;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        return SdkPrivateStep.builder()
            .withTitle("VApp templates configuration")
            .withDescription("#wizard.vmware-manage-private-tenant-wizard.tenant.fifth-step.help")
            .withId(4)
            .withData(SdkPrivateStepData.builder().build())
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
        SdkPrivateStep thirdStep = PrivateWizardUtils.getStepById(3, wizard.getStep());
        String tenantName = PrivateWizardUtils.getTextValue(firstStep, VmwareConfigurationWizardConstant.TENANT_NAME);
        String regionName = PrivateWizardUtils.getSelectedOptionItem(firstStep, VmwareConfigurationWizardConstant.REGION_NAME_ITEM).getTitle();
        String orgName = PrivateWizardUtils.getSelectedOptionItem(secondStep, VmwareConfigurationWizardConstant.ORGANIZATION_SELECT_ITEM).getTitle();
        SdkOptionItem vdcItem = PrivateWizardUtils.getSelectedOptionItem(thirdStep, VmwareConfigurationWizardConstant.VDC_SELECT_ITEM);
        String network = PrivateWizardUtils.getSelectedOptionItem(vdcItem.getSelect(), VmwareConfigurationWizardConstant.NETWORK_SELECT_ITEM).getTitle();
        String storage = PrivateWizardUtils.getSelectedOptionItem(vdcItem.getSelect(), VmwareConfigurationWizardConstant.STORAGE_PROFILE_SELECT_ITEM).getTitle();
        wizard.getMeta().put(SdkPrivateWizard.REGION_NAME, regionName);
        wizard.getMeta().put(SdkPrivateWizard.TENANT_NAME, tenantName);
        wizard.getMeta().put(SdkPrivateWizard.ORG_NAME, orgName);
        wizard.getMeta().put(SdkPrivateWizard.NETWORK, network);
        wizard.getMeta().put(SdkPrivateWizard.VDC_NAME, vdcItem.getTitle());
        wizard.getMeta().put(SdkPrivateWizard.STORAGE_NAME, storage);
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep step = PrivateWizardUtils.getStepById(4, wizard.getStep());
        SdkTableItem templatesTable = PrivateWizardUtils.findItem(step.getData().getTable(), VmwareConfigurationWizardConstant.TEMPLATES_TABLE,
            SdkTableItem::getName);
        List<SdkTableRowItem> selectedFlavors = PrivateWizardUtils.getSelectedRowForTable(templatesTable);
        if (selectedFlavors.size() == 0) {
            templatesTable.setServerError("At least one template should be specified");
            wizard.invalidate();
        }
    }
}
