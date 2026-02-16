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

package io.maestro3.agent.service.configuration;

import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.agent.util.PrivateWizardUtils;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkCellItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkOptionItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkSelectItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableHeaderItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableHeaderType;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableItem;
import io.maestro3.sdk.v3.model.agent.wizard.item.SdkTableRowItem;
import org.joda.time.DateTime;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class VmwareWizardItems {
    private static final String YYYY_MM_DD_FORMAT = "yyyy-MM-dd";
    private static final DateTimeFormatter FORMATTER_YYYY_MM_DD = DateTimeFormatter.ofPattern(YYYY_MM_DD_FORMAT);

    public static SdkSelectItem buildSelectRegions(List<VCloud> regions, String regionName) {
        List<SdkOptionItem> options = new ArrayList<>();
        for (VCloud region : regions) {
            SdkOptionItem optionItem = PrivateWizardUtils.getOptionItem(region.getRegionAlias(),
                String.format("%s%s%s", region.getRegionAlias(), VmwareConfigurationWizardConstant.SEPARATOR, region.getId()), false);
            if (region.getRegionAlias().equals(regionName)) {
                optionItem.setSelected(true);
            }
            options.add(optionItem);
        }
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.REGION_NAME_ITEM)
            .withTitle("Private region")
            .withType("list")
            .withDescription("Regions that were configured on private agent")
            .withOrder("0")
            .withOptions(options)
            .withSelectedIndex(PrivateWizardUtils.getAndFixSingleSelectedIndex(options))
            .build();
    }

    public static SdkSelectItem buildSelectOrganization(List<Organization> orgs) {
        List<SdkOptionItem> options = new ArrayList<>();
        for (Organization org : orgs) {
            SdkOptionItem optionItem = PrivateWizardUtils.getOptionItem(org.getOrganizationName(),
                String.format("%s%s%s", org.getOrganizationHref(), VmwareConfigurationWizardConstant.SEPARATOR, org.getOrganizationId()), false);
            options.add(optionItem);
        }
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.ORGANIZATION_SELECT_ITEM)
            .withTitle("Organization")
            .withType("list")
            .withDescription("Available organization for activation")
            .withOrder("0")
            .withOptions(options)
            .withSelectedIndex(PrivateWizardUtils.getAndFixSingleSelectedIndex(options))
            .build();
    }

    public static SdkSelectItem buildSelectNetworks(VDC vdc) {
        List<SdkOptionItem> options = new ArrayList<>();
        for (VDCResourceModel netModel : vdc.getNetworks()) {
            SdkOptionItem optionItem = PrivateWizardUtils.getOptionItem(netModel.getName(),
                String.format("%s%s%s", netModel.getUrl(), VmwareConfigurationWizardConstant.SEPARATOR, netModel.getId()), false);
            options.add(optionItem);
        }
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.NETWORK_SELECT_ITEM)
            .withTitle("Network")
            .withType("list")
            .withDescription("Available networks")
            .withOrder("2")
            .withOptions(options)
            .withSelectedIndex(PrivateWizardUtils.getAndFixSingleSelectedIndex(options))
            .build();
    }

    public static SdkSelectItem buildSelectVdc(Map<String, VDC> vdcs) {
        List<SdkOptionItem> options = new ArrayList<>();
        for (Map.Entry<String, VDC> vdcEntry : vdcs.entrySet()) {
            SdkOptionItem optionItem = PrivateWizardUtils.getOptionItem(vdcEntry.getKey(),
                String.format("%s%s%s", vdcEntry.getValue().getUrl(), VmwareConfigurationWizardConstant.SEPARATOR,
                    vdcEntry.getValue().getVmwareId()), false,
                buildSelectStorages(vdcEntry.getValue()),
                buildSelectNetworks(vdcEntry.getValue()));
            options.add(optionItem);
        }
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.VDC_SELECT_ITEM)
            .withTitle("VDC")
            .withType("list")
            .withDescription("Available VDC on selected organization")
            .withOrder("1")
            .withOptions(options)
            .withSelectedIndex(PrivateWizardUtils.getAndFixSingleSelectedIndex(options))
            .build();
    }

    public static SdkSelectItem buildSelectStorages(VDC vdc) {
        List<SdkOptionItem> options = new ArrayList<>();
        for (VDCResourceModel storageModel : vdc.getStorageProfiles()) {
            SdkOptionItem optionItem = PrivateWizardUtils.getOptionItem(storageModel.getName(),
                String.format("%s%s%s", storageModel.getUrl(), VmwareConfigurationWizardConstant.SEPARATOR, storageModel.getId()), false);
            options.add(optionItem);
        }
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.STORAGE_PROFILE_SELECT_ITEM)
            .withTitle("Storage profile")
            .withType("list")
            .withDescription("Available storage profiles")
            .withOrder("3")
            .withOptions(options)
            .withSelectedIndex(PrivateWizardUtils.getAndFixSingleSelectedIndex(options))
            .build();
    }

    public static SdkTableItem buildImagesTable(List<VAppTemplate> images) {
        List<SdkTableHeaderItem> headers = new ArrayList<>();
        headers.add(SdkTableHeaderItem.builder().withTitle("Name").withName("name").build());
        headers.add(SdkTableHeaderItem.builder().withTitle("Catalog").withName("catalog").build());
        headers.add(SdkTableHeaderItem.builder().withTitle("Created at").withName("created").build());
        headers.add(buildCheckboxHeader());
        return SdkTableItem.builder()
            .withName(VmwareConfigurationWizardConstant.TEMPLATES_TABLE)
            .withOrder("0")
            .withHeaders(headers)
            .withRow(buildImageTableRows(images))
            .withTitle("Available vApp templates")
            .withDescription("Select vApp template to use its in maestro")
            .build();
    }

    private static List<SdkTableRowItem> buildImageTableRows(List<VAppTemplate> images) {
        List<SdkTableRowItem> rows = new ArrayList<>();
        images.stream()
            .sorted(Comparator.comparing(VAppTemplate::getName).thenComparing(VAppTemplate::getDateCreated))
            .forEach(image -> {
                List<SdkCellItem> cells = new ArrayList<>();
                cells.add(buildBaseCell(image.getName(), image.getName()));
                String createdAt = getYearMonthDayUtcString(new DateTime(image.getDateCreated()));
                cells.add(buildBaseCell(image.getCatalogName(), image.getCatalogName()));
                cells.add(buildBaseCell(createdAt, createdAt));
                cells.add(buildBooleanCell(false));
                rows.add(SdkTableRowItem.builder().withCell(cells)
                    .withHiddenData("id", image.getVmwareId())
                    .withHiddenData("name", image.getName())
                    .withHiddenData("public", image.isPublic() ? "true" : null)
                    .withHiddenData("href", image.getHref()).build());
            });
        return rows;
    }

    private static List<SdkTableRowItem> buildShapesRows(List<String> shapes) {
        List<SdkTableRowItem> rows = new ArrayList<>();
        try {
            shapes.stream()
                .sorted()
                .forEach(shape -> {
                    List<SdkCellItem> cells = new ArrayList<>();
                    String[] shapeParams = shape.split("\\.");
                    cells.add(buildBaseEditableCell(shapeParams[0]));
                    cells.add(buildBaseEditableCell(shapeParams[1]));
                    cells.add(buildBaseEditableCell(shapeParams[2]));
                    cells.add(buildBaseEditableCell(shapeParams[3]));
                    rows.add(SdkTableRowItem.builder().withCell(cells).build());
                });
            return rows;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private static SdkCellItem buildBaseCell(String title, String value) {
        return SdkCellItem.builder()
            .withValue(value)
            .withTitle(title)
            .withDisabled(true)
            .build();
    }

    private static SdkCellItem buildBaseEditableCell(String title) {
        return SdkCellItem.builder()
            .withValue(title)
            .withTitle(title)
            .withDisabled(true)
            .build();
    }

    private static SdkCellItem buildBooleanCell(boolean value) {
        return SdkCellItem.builder()
            .withValue(String.valueOf(value))
            .withDisabled(false)
            .build();
    }

    private static String getYearMonthDayUtcString(DateTime dateTime) {
        return FORMATTER_YYYY_MM_DD.format(toLocalDateTime(dateTime));
    }


    private static LocalDateTime toLocalDateTime(DateTime dateTime) {
        return LocalDateTime.ofInstant(dateTime.toDate().toInstant(), ZoneId.of("UTC"));
    }

    private static SdkTableHeaderItem buildCheckboxHeader() {
        return SdkTableHeaderItem.builder()
            .withName("needConfirmation")
            .withTitle("Activate")
            .withType(SdkTableHeaderType.CHECKBOX)
            .build();
    }

    public static SdkTableItem buildShapesTable(List<String> defaultShapes) {
        List<SdkTableHeaderItem> headers = new ArrayList<>();
        headers.add(SdkTableHeaderItem.builder().withTitle("Name").withName("name").build());
        headers.add(SdkTableHeaderItem.builder().withTitle("vCPU").withName("vcpu").build());
        headers.add(SdkTableHeaderItem.builder().withTitle("RAM (Mb)").withName("ram").build());
        headers.add(SdkTableHeaderItem.builder().withTitle("Storage (Gb)").withName("storage").build());
        return SdkTableItem.builder()
            .withName(VmwareConfigurationWizardConstant.SHAPES_TABLE_ITEM)
            .withOrder("1")
            .withHeaders(headers)
            .withRow(Collections.emptyList())
            .withTitle("Vmware shapes configuration")
            .withRow(buildShapesRows(defaultShapes))
            .withCanAdd(true)
            .withCanRemove(true)
            .withDescription("Create vmware shapes to use its as shapes in maestro")
            .build();
    }

    public static SdkSelectItem buildEnableManagementSelectItem() {
        List<SdkOptionItem> optionItems = Collections.singletonList(PrivateWizardUtils.getOptionItem("Enable management", true));
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.ENABLE_MANAGEMENT_ITEM)
            .withType("BOX")
            .withOrder("3")
            .withDescription("Enable vm management")
            .withMultiple(true)
            .withSelectedIndex(0)
            .withOptions(optionItems)
            .build();
    }

    public static SdkSelectItem buildInitScriptSelectItem() {
        List<SdkOptionItem> optionItems = Collections.singletonList(PrivateWizardUtils.getOptionItem("Enable init scripts", true));
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.INIT_SCRIPT_ITEM)
            .withType("BOX")
            .withOrder("3")
            .withDescription("Enable init scripts for vm")
            .withMultiple(true)
            .withSelectedIndex(0)
            .withOptions(optionItems)
            .build();
    }

    public static SdkSelectItem buildDescriberModeSelect() {
        List<SdkOptionItem> options = new ArrayList<>();
        for (String mode : Arrays.asList(VmwareConfigurationWizardConstant.ALL_MODE, VmwareConfigurationWizardConstant.MAESTRO_MODE)) {
            options.add(PrivateWizardUtils.getOptionItem(mode, false));
        }
        return SdkSelectItem.builder()
            .withName(VmwareConfigurationWizardConstant.DESCRIBER_SELECT_ITEM)
            .withTitle("Describer mode")
            .withType("list")
            .withDescription("Default describer mode that will be used for vm on this tenant")
            .withOrder("1")
            .withOptions(options)
            .withSelectedIndex(PrivateWizardUtils.getAndFixSingleSelectedIndex(options))
            .build();
    }

    private VmwareWizardItems() {
    }
}
