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

import com.google.common.cache.Cache;
import io.maestro3.agent.service.configuration.VmwareConfigurationWizardConstant;
import io.maestro3.agent.util.PrivateWizardUtils;
import io.maestro3.sdk.internal.util.CollectionUtils;
import io.maestro3.sdk.internal.util.StringUtils;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStep;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateStepData;
import io.maestro3.sdk.v3.model.agent.wizard.SdkPrivateWizard;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkCellItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableRowItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

@Service
public class VmwarePrivateActivateRegionThirdStepProcessor extends AbstractVmwareActivateRegionStepProcessor {
    private static final Logger LOG = LoggerFactory.getLogger(VmwarePrivateActivateRegionThirdStepProcessor.class);
    private Cache<String, Map<String, Object>> paramsCache;

    private static final int MAX_CPU_COUNT = 100;
    private static final int MAX_RAM_MB = 102_400;
    private static final int MAX_STORAGE_GB = 200;

    @Autowired
    public VmwarePrivateActivateRegionThirdStepProcessor(Cache<String, Map<String, Object>> paramsCache) {

        this.paramsCache = paramsCache;
    }

    @Override
    public int getId() {
        return 3;
    }

    @Override
    public SdkPrivateStep buildFirstStepData(String currentWizardId, SdkPrivateWizard wizard) {
        return SdkPrivateStep.builder()
            .withTitle("Region shapes setup")
            .withDescription("#wizard.vmware-manage-private-cloud-wizard.forth-step.help")
            .withId(3)
            .withData(SdkPrivateStepData.builder().build())
            .build();
    }

    @Override
    public void prepareNextStep(SdkPrivateWizard wizard) {
        try {
            Map<String, Object> stringObjectMap = paramsCache.get(wizard.getId(), HashMap::new);
            stringObjectMap.put(VmwareConfigurationWizardConstant.WIZARD_CACHE_PARAM, wizard);
        } catch (ExecutionException e) {
            LOG.error("Cache error", e);
        }
        SdkPrivateStep secondStep = PrivateWizardUtils.getStepById(2, wizard.getStep());
        String regionName = PrivateWizardUtils.getTextValue(secondStep,
            VmwareConfigurationWizardConstant.REGION_NAME_ITEM);
        SdkPrivateStep firstStep = PrivateWizardUtils.getStepById(1, wizard.getStep());
        String username = PrivateWizardUtils.getTextValue(firstStep,
            VmwareConfigurationWizardConstant.USERNAME);
        String server = PrivateWizardUtils.getTextValue(firstStep,
            VmwareConfigurationWizardConstant.SERVER_ITEM);
        String apiVersion = PrivateWizardUtils.getSelectedOptionItem(firstStep.getData().getSelect(),
            VmwareConfigurationWizardConstant.API_VERSION_ITEM).getTitle();
        wizard.getMeta().put(SdkPrivateWizard.REGION_NAME, regionName);
        wizard.getMeta().put(SdkPrivateWizard.SERVER, server);
        wizard.getMeta().put(SdkPrivateWizard.USERNAME, username);
        wizard.getMeta().put(SdkPrivateWizard.API_VERSION, apiVersion);
    }

    @Override
    public void validate(SdkPrivateWizard wizard) {
        SdkPrivateStep thirdStep = PrivateWizardUtils.getStepById(3, wizard.getStep());
        SdkTableItem shapeTable = PrivateWizardUtils.findItem(thirdStep.getData().getTable(),
            VmwareConfigurationWizardConstant.SHAPES_TABLE_ITEM, SdkTableItem::getName);
        List<SdkTableRowItem> rows = shapeTable.getRow().stream()
            .filter(row -> !Boolean.TRUE.equals(row.getDeleted()))
            .collect(Collectors.toList());
        if (CollectionUtils.isEmpty(rows)) {
            shapeTable.setServerError("Shapes can't be empty, please add at least one shape");
            wizard.invalidate();
        }
        for (SdkTableRowItem row : rows) {
            if (Boolean.FALSE.equals(row.getDeleted())) {
                List<SdkCellItem> cells = row.getCell();
                String shapeName = (String) cells.get(0).getValue();
                String cpuCountString = (String) cells.get(1).getValue();
                String ramCountString = (String) cells.get(2).getValue();
                String storageCountString = (String) cells.get(3).getValue();
                if (!VmwareConfigurationWizardConstant.SHAPE_NAME_REGEX_PATTERN.matcher(shapeName).matches()) {
                    shapeTable.setServerError(String.format("Shapes can't be named as '%s'. %s", shapeName, VmwareConfigurationWizardConstant.SHAPE_NAME_REGEX_ERROR));
                    wizard.invalidate();
                }
                String error = "";
                error += validateShapeParam(cpuCountString, 1, MAX_CPU_COUNT,
                    String.format("Incorrect CPU count for shape '%s'. Value should be correct integer from 1 to %s. ", shapeName, MAX_CPU_COUNT));
                error += validateShapeParam(ramCountString, 512, MAX_RAM_MB,
                    String.format("Incorrect RAM count for shape '%s'. Value should be correct integer from 512 to %s. ", shapeName, MAX_RAM_MB));
                error += validateShapeParam(storageCountString, 10, MAX_STORAGE_GB,
                    String.format("Incorrect storage count for shape '%s'. Value should be correct integer from 10 to %s. ", shapeName, MAX_STORAGE_GB));
                if (StringUtils.isNotBlank(error)) {
                    shapeTable.setServerError(error);
                    wizard.invalidate();
                    return;
                }
            }
        }
    }

    private String validateShapeParam(String stringValue, int minValue, int maxValue, String error) {
        try {
            int value = Integer.parseInt(stringValue);
            if (value < minValue || value > maxValue) {
                return error;
            }
        } catch (Exception ex) {
            return error;
        }
        return "";
    }
}
