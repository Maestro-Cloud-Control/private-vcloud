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

import io.maestro3.agent.client.IVCloudHttpClient;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.service.configuration.VmwareConfigurationWizardConstant;
import io.maestro3.agent.service.configuration.VmwareWizardItems;
import io.maestro3.agent.util.PrivateWizardUtils;
import io.maestro3.sdk.internal.util.StringUtils;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStep;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStepData;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateWizard;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkOptionItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class VmwarePrivateActivateRegionFirstStepProcessor extends AbstractVmwareActivateRegionStepProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(VmwarePrivateActivateRegionFirstStepProcessor.class);
    private static final String NO_REGION_ALIAS = null;

    private final IVCloudHttpClient cloudHttpClient;

    @Autowired
    public VmwarePrivateActivateRegionFirstStepProcessor(IVCloudHttpClient cloudHttpClient) {
        this.cloudHttpClient = cloudHttpClient;
    }

    @Override
    public int getId() {
        return 1;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        SdkPrivateStepData data = SdkPrivateStepData.builder()
            .withText(Arrays.asList(
                PrivateWizardUtils.textItem(VmwareConfigurationWizardConstant.SERVER_ITEM, "Server URL", "Cloud director URL",
                    "Url for vcloud director api", "1", VmwareConfigurationWizardConstant.URL_REGEX,
                    "Parameter should be correct url"),
                PrivateWizardUtils.textItem(VmwareConfigurationWizardConstant.USERNAME, "Username", "Username",
                    "Username from vcloud director user", "2",
                    VmwareConfigurationWizardConstant.DEFAULT_REGEX, VmwareConfigurationWizardConstant.DEFAULT_REGEX_ERROR),
                PrivateWizardUtils.securedTextItem(VmwareConfigurationWizardConstant.PASSWORD_ITEM, "Password",
                    "Password", "Password from vcloud director user", "3",
                    VmwareConfigurationWizardConstant.DEFAULT_REGEX, VmwareConfigurationWizardConstant.DEFAULT_REGEX_ERROR)
            ))
            .withSelect(Collections.singletonList(
                PrivateWizardUtils.selectItem(VmwareConfigurationWizardConstant.API_VERSION_ITEM, "Api version", "OpenStack version", "8",
                    Arrays.stream(VmwareConfigurationWizardConstant.SUPPORTED_API_VERSIONS.values())
                        .sorted(Comparator.comparing(VmwareConfigurationWizardConstant.SUPPORTED_API_VERSIONS::getTitle))
                        .map(v -> PrivateWizardUtils.getOptionItem(v.getTitle(), v.getValue(), false))
                        .collect(Collectors.toList()))
            ))
            .build();
        return SdkPrivateStep.builder()
            .withTitle("Credentials setup")
            .withDescription("#wizard.vmware-manage-private-cloud-wizard.second-step.help")
            .withId(1)
            .withData(data)
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        List<SdkPrivateStep> steps = wizard.getStep();
        SdkPrivateStep step = PrivateWizardUtils.getStepById(2, steps);
        SdkPrivateStepData stepData = step.getData();
        stepData.setText(Collections.singletonList(
            PrivateWizardUtils.textItem(VmwareConfigurationWizardConstant.REGION_NAME_ITEM, "Maestro region name",
                "Maestro region name", "Name that will be used for this project in maestro", "0",
                VmwareConfigurationWizardConstant.REGION_TENANT_NAME_REGEX, VmwareConfigurationWizardConstant.REGION_TENANT_NAME_REGEX_ERROR)));
        stepData.getSelect().add(VmwareWizardItems.buildEnableManagementSelectItem());
        stepData.getSelect().add(VmwareWizardItems.buildInitScriptSelectItem());
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        String server = PrivateWizardUtils.getTextValue(firstStep, VmwareConfigurationWizardConstant.SERVER_ITEM);
        String username = PrivateWizardUtils.getTextValue(firstStep, VmwareConfigurationWizardConstant.USERNAME);
        String password = PrivateWizardUtils.getTextValue(firstStep, VmwareConfigurationWizardConstant.PASSWORD_ITEM);
        SdkOptionItem apiVersionOption = PrivateWizardUtils.getSelectedOptionItem(firstStep.getData().getSelect(),
            VmwareConfigurationWizardConstant.API_VERSION_ITEM);
        VCloud cloud = new VCloud(server,
            apiVersionOption.getValue(),
            NO_REGION_ALIAS,
            username,
            password,
            true,
            null,
            true);
        int clientTimeout = 15;
        String authToken = null;
        try {
            authToken = cloudHttpClient.getAuthToken(cloud, clientTimeout, true);
        } catch (Exception ex) {
            LOG.error("Failed to receive authToken for url {}", server, ex);
        }
        if (StringUtils.isBlank(authToken)) {
            firstStep.getData().getMessage().add(PrivateWizardUtils.messageWarningItem("errorAuth",
                "Failed to execute auth request with the specified parameters. Please review them and try submitting them again.", "0"));
            wizard.invalidate();
        }
    }
}
