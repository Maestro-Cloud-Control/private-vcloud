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

package io.maestro3.agent.service.configuration.step.region;

import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.service.configuration.VmwareConfigurationWizardConstant;
import io.maestro3.agent.service.configuration.VmwareWizardItems;
import io.maestro3.agent.util.PrivateWizardUtils;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStep;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStepData;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateWizard;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTextItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
public class VmwarePrivateActivateRegionSecondStepProcessor extends AbstractVmwareActivateRegionStepProcessor {
    private final IVmwareRegionRepository regionRepository;
    private final List<String> defaultShapes;

    @Autowired
    public VmwarePrivateActivateRegionSecondStepProcessor(IVmwareRegionRepository regionRepository,
                                                          @Value("${vmware.configuration.shapes.preset}") List<String> defaultShapes) {
        this.defaultShapes = defaultShapes;
        this.regionRepository = regionRepository;
    }

    @Override
    public int getId() {
        return 2;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        return SdkPrivateStep.builder()
            .withTitle("Region parameters setup")
            .withDescription("#wizard.vmware-manage-private-cloud-wizard.third-step.help")
            .withId(2)
            .withData(SdkPrivateStepData.builder().build())
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        List<SdkPrivateStep> steps = wizard.getStep();
        SdkPrivateStep step = PrivateWizardUtils.getStepById(3, steps);
        step.getData().setTable(Collections.singletonList(VmwareWizardItems.buildShapesTable(defaultShapes)));
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep step = PrivateWizardUtils.getStepById(2, wizard.getStep());
        SdkTextItem regionAliasItem = PrivateWizardUtils.getTextItem(step, VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
        VCloud existingRegion = regionRepository.findByAliasInCloud(regionAliasItem.getValue());
        if (existingRegion != null){
            regionAliasItem.setServerError("Region already exists");
            wizard.invalidate();
        }
    }
}
