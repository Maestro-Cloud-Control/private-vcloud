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

package io.maestro3.agent.util;

import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.VmwareShape;
import io.maestro3.agent.model.base.DiskState;
import io.maestro3.agent.model.base.IWithTags;
import io.maestro3.agent.model.base.ResourceTag;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.cadf.ICadfAction;
import io.maestro3.cadf.model.CadfActions;
import io.maestro3.cadf.model.CadfAttachment;
import io.maestro3.cadf.model.CadfAuditEvent;
import io.maestro3.cadf.model.CadfEventType;
import io.maestro3.cadf.model.CadfMeasurement;
import io.maestro3.cadf.model.CadfOutcomes;
import io.maestro3.cadf.model.CadfResource;
import io.maestro3.cadf.model.CadfResourceTypes;
import io.maestro3.cadf.model.CadfTag;
import io.maestro3.sdk.internal.util.CollectionUtils;
import io.maestro3.sdk.internal.util.DateUtils;
import io.maestro3.sdk.internal.util.JsonUtils;
import io.maestro3.sdk.internal.util.StringUtils;
import io.maestro3.sdk.v3.model.SdkCloud;
import io.maestro3.sdk.v3.model.agent.vcloud.SdkVCloudDiskInfo;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import org.bson.types.ObjectId;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


public final class CadfUtils {

    private static final String ID_NAMESPACE = "maestro2:";

    private static final CadfResource SYSTEM = CadfResource.builder()
            .ofType(CadfResourceTypes.system())
            .withId(ID_NAMESPACE + "SYSTEM")
            .withName("System")
            .build();

    private static final CadfResource UNKNOWN = CadfResource.builder()
            .ofType(CadfResourceTypes.unknown())
            .withId(ID_NAMESPACE + "PRIVATE_AGENT")
            .withName("System")
            .build();

    public static final String STRING_CONTENT_TYPE = "string";
    public static final String BOOLEAN_CONTENT_TYPE = "boolean";

    public static CadfResource createInstanceTarget(String instanceId) {
        return CadfResource.builder()
                .ofType(CadfResourceTypes.compute().machine().vm())
                .withId(ID_NAMESPACE + instanceId)
                .withName(instanceId)
                .build();
    }

    public static List<CadfMeasurement> resolveInstanceMeasurements(VM vm) {
        List<CadfMeasurement> result = new ArrayList<>();

        CadfMeasurement measurement = CadfMeasurement.builder()
                .withMetricId(ID_NAMESPACE + "vmCpuCount")
                .withResult(vm.getCpu())
                .build();
        result.add(measurement);

        measurement = CadfMeasurement.builder()
                .withMetricId(ID_NAMESPACE + "vmMemoryMB")
                .withResult(vm.getMemory())
                .build();
        result.add(measurement);

        return result;
    }

    public static List<CadfAttachment> resolveInstanceAttachments(ICadfAction action,
                                                                  VCloud region,
                                                                  Organization tenant,
                                                                  VM vmFromProvider,
                                                                  VM vmFromRepository,
                                                                  VAppTemplate vAppTemplate, VApp vApp) {
        List<CadfAttachment> result = new ArrayList<>();
        VM vm = vmFromProvider != null ? vmFromProvider : vmFromRepository;

        CadfAttachment<Object> cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "type");
        cadfAttachment.setContent("VmwareInstance");
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>("request", "request");
        Map<String, String> requestParameters = new HashMap<>();
        requestParameters.put("tenant", tenant.getTenantAlias());
        requestParameters.put("region", region.getRegionAlias());
        requestParameters.put("cloud", SdkCloud.VMWARE.name());
        requestParameters.put("instanceId", vm.getVmId());
        cadfAttachment.setContent(requestParameters);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "instanceState");
        cadfAttachment.setContent(vmFromProvider == null
                ? SdkInstanceState.TERMINATED.getStateName()
                : vmFromProvider.getStatus().getStateName());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "shape");
        cadfAttachment.setContent(vmFromProvider == null
                ? getShapeByCpuAndMemory(region, vmFromRepository)
                : getShapeByCpuAndMemory(region, vmFromProvider));
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "machineImage");
        cadfAttachment.setContent(vAppTemplate != null ? vAppTemplate.getAlias() : "CUSTOM");
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "tenantName");
        cadfAttachment.setContent(tenant.getTenantAlias());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "regionName");
        cadfAttachment.setContent(region.getRegionAlias());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "vmName");
        cadfAttachment.setContent(vm.getName());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "vmVdc");
        cadfAttachment.setContent(vm.getVdc());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "vmOs");
        cadfAttachment.setContent(vm.getOsType());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "vAppName");
        cadfAttachment.setContent(vApp != null ? vApp.getName() : null);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "vmDescription");
        cadfAttachment.setContent(vm.getDescription());
        result.add(cadfAttachment);

        List<DiskModel> attachedDisks = vm.getAttachedDisks();
        if (CollectionUtils.isNotEmpty(attachedDisks)) {
            List<SdkVCloudDiskInfo> diskInfos = attachedDisks.stream()
                    .map(disk -> new SdkVCloudDiskInfo(disk.getStorageProfileName(), disk.getSizeInGb(),
                            disk.getDiskAttachId(), disk.getNamedDiskId(), disk.getDiskName()))
                    .collect(Collectors.toList());
            cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "vmStorageInfo");
            cadfAttachment.setContent(JsonUtils.convertObjectToJson(diskInfos));
            result.add(cadfAttachment);
        }

        // TODO: 2/12/2019 change handling of missed attachments on server side
        String ipAddress = vm.getIpAddress();
        if (StringUtils.isNotBlank(ipAddress)) {
            cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "privateIp");
            cadfAttachment.setContent(ipAddress);
            result.add(cadfAttachment);

            // TODO: 2/12/2019 change handling of missed attachments on server side
            cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "publicIp");
            cadfAttachment.setContent(ipAddress);
            result.add(cadfAttachment);
        }

        // TODO: 2/12/2019 change handling of missed attachments on server side
        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "privateDnsName");
        cadfAttachment.setContent(vm.getDnsAddress());
        result.add(cadfAttachment);

        // TODO: 2/12/2019 change handling of missed attachments on server side
        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "publicDnsName");
        cadfAttachment.setContent(vm.getDnsAddress());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "searchId");
        cadfAttachment.setContent(vm.getVmId());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "keyName");
        cadfAttachment.setContent(null);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "availabilityZone");
        cadfAttachment.setContent(null);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>("date", "createdDate");
        cadfAttachment.setContent(vm.getCreatedDate());
        result.add(cadfAttachment);


        cadfAttachment = new CadfAttachment<>("date", "updatedDate");
        Date updatedDate = vm.getUpdatedDate();
        cadfAttachment.setContent(updatedDate != null ? updatedDate : new Date());
        result.add(cadfAttachment);

        String name = vm.getName();
        if (StringUtils.isNotBlank(name)) {
            result.add(CadfAttachment.<String>builder()
                    .withContentType(STRING_CONTENT_TYPE)
                    .withName("name")
                    .withContent(name)
                    .build());
        }

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "description");
        cadfAttachment.setContent(VMWareEventTypeActionMapping.getDescriptionByCadfAction(action));
        result.add(cadfAttachment);


        return result;
    }

    public static CadfResource createVolumeTarget(String volumeId) {
        return CadfResource.builder()
                .ofType(CadfResourceTypes.storage().volume())
                .withId(ID_NAMESPACE + volumeId)
                .withName(volumeId)
                .build();
    }

    public static List<CadfTag> prepareCadfTags(IWithTags resource) {
        List<CadfTag> tags = new ArrayList<>();
        if (resource == null || CollectionUtils.isEmpty(resource.getTags())) {
            return tags;
        }
        for (ResourceTag tag : resource.getTags()) {
            CadfTag cadfTag = new CadfTag();
            cadfTag.setName(tag.getKey());
            cadfTag.setValue(tag.getValue());
            tags.add(cadfTag);
        }
        return tags;
    }

    public static List<CadfMeasurement> resolveVolumeMeasurements(int diskSizeGb) {
        List<CadfMeasurement> result = new ArrayList<>();

        CadfMeasurement<String> measurement = CadfMeasurement.<String>builder()
                .withMetricId(ID_NAMESPACE + "volSizeMb")
                .withResult(String.valueOf(diskSizeGb * 1024))
                .build();
        result.add(measurement);

        return result;
    }

    public static List<CadfAttachment> resolveVolumeAttachments(VCloud cloud, Organization organization, Disk disk,
                                                                String volumeId, DiskState state) {
        List<CadfAttachment> result = new ArrayList<>();

        CadfAttachment<Object> cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "tenantName");
        cadfAttachment.setContent(organization.getTenantAlias());
        result.add(cadfAttachment);

        if (StringUtils.isNotBlank(disk.getVmWareVMId())) {
            cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "instanceId");
            cadfAttachment.setContent(disk.getVmWareVMId());
            result.add(cadfAttachment);
        }
        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "regionName");
        cadfAttachment.setContent(cloud.getRegionAlias());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "volumeId");
        cadfAttachment.setContent(volumeId == null ? disk.getVmId() : volumeId);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "volumeUuid");
        cadfAttachment.setContent(disk.getVmId());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(BOOLEAN_CONTENT_TYPE, "namedDisk");
        cadfAttachment.setContent(true);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "cloud");
        cadfAttachment.setContent(SdkCloud.VMWARE.name());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "diskName");
        cadfAttachment.setContent(disk.getName());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "state");
        cadfAttachment.setContent(state.getStateString());
        result.add(cadfAttachment);

        return result;
    }

    public static List<CadfAttachment> resolveVolumeAttachments(VCloud cloud, Organization organization, DiskModel disk,
                                                                String instanceId, String maestroDiskId, DiskState state) {
        List<CadfAttachment> result = new ArrayList<>();

        CadfAttachment<Object> cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "tenantName");
        cadfAttachment.setContent(organization.getTenantAlias());
        result.add(cadfAttachment);

        if (StringUtils.isNotBlank(instanceId)) {
            cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "instanceId");
            cadfAttachment.setContent(instanceId);
            result.add(cadfAttachment);
        }
        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "regionName");
        cadfAttachment.setContent(cloud.getRegionAlias());
        result.add(cadfAttachment);

        String diskId = disk.getNamedDiskId() != null ? disk.getNamedDiskId() : disk.getDiskAttachId();
        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "volumeId");
        cadfAttachment.setContent(maestroDiskId == null ? diskId : maestroDiskId);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "volumeUuid");
        cadfAttachment.setContent(diskId);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(BOOLEAN_CONTENT_TYPE, "namedDisk");
        cadfAttachment.setContent(disk.getNamedDiskId() != null);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "diskName");
        cadfAttachment.setContent(disk.getDiskName());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "cloud");
        cadfAttachment.setContent(SdkCloud.VMWARE.name());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "state");
        cadfAttachment.setContent(state.getStateString());
        result.add(cadfAttachment);

        return result;
    }

    private static String getShapeByCpuAndMemory(VCloud cloud, VM vm) {
        if (cloud.getAllowedShapes() != null) {
            for (VmwareShape allowedShape : cloud.getAllowedShapes()) {
                if (allowedShape.getCpuCount() == vm.getCpu() && allowedShape.getMemorySizeMb() == vm.getMemory()) {
                    return allowedShape.getNameAlias();
                }
            }
        }
        return "CUSTOM";
    }

    public static CadfAuditEvent generateCadfAuditEvent(ICadfAction action,
                                                        Date date,
                                                        String actionId,
                                                        CadfResource target,
                                                        List<CadfMeasurement> measurements,
                                                        List<CadfAttachment> attachments) {
        return generateCadfAuditEvent(action, date, actionId, target, measurements, attachments, new ArrayList<>());
    }

    public static CadfAuditEvent generateVolumeErrorAuditEvent(String tenantName, String regionName, String volumeId,
                                                               SdkCloud cloud) {

        List<CadfAttachment> result = new ArrayList<>();

        CadfAttachment<Object> cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "tenantName");
        cadfAttachment.setContent(tenantName);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "regionName");
        cadfAttachment.setContent(regionName);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "volumeId");
        cadfAttachment.setContent(volumeId);
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "cloud");
        cadfAttachment.setContent(cloud.name());
        result.add(cadfAttachment);

        cadfAttachment = new CadfAttachment<>(STRING_CONTENT_TYPE, "state");
        cadfAttachment.setContent("error");
        result.add(cadfAttachment);

        Date date = DateTime.now().withZone(DateTimeZone.UTC).toDate();

        CadfResource target = CadfUtils.createVolumeTarget(volumeId);
        String actionId = new ObjectId().toHexString();

        return generateCadfAuditEvent(CadfActions.error(), date, actionId, target, new ArrayList<>(), result);
    }

    public static CadfAuditEvent generateCadfAuditEvent(ICadfAction action,
                                                        Date date,
                                                        String actionId,
                                                        CadfResource target,
                                                        List<CadfMeasurement> measurements,
                                                        List<CadfAttachment> attachments,
                                                        List<CadfTag> cadfTags) {
        return CadfAuditEvent.builder()
                .withId(ID_NAMESPACE + actionId)
                .withAction(action)
                .withEventTime(DateUtils.formatDate(date, DateUtils.CADF_FORMAT_TIME))
                .withEventType(CadfEventType.ACTIVITY)
                // TODO: 2/12/2019 provide normal initiator
                .withInitiator(UNKNOWN)
                .withObserver(SYSTEM)
                .withTarget(target)
                .withOutcome(CadfOutcomes.success()) // all billing events are of this type, need to add logic to convert other events
                .withMeasurements(measurements)
                .withAttachments(attachments)
                .withTags(cadfTags)
                .build();
    }

    private CadfUtils() {
    }
}
