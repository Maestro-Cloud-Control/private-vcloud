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
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vapp.VMModel;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.sdk.v3.model.instance.SdkInstance;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import io.maestro3.sdk.v3.model.instance.SdkInstances;
import io.maestro3.sdk.v3.model.instance.SdkVMWareInstance;
import io.maestro3.sdk.v3.model.instance.SdkVolume;
import io.maestro3.sdk.v3.request.instance.RunInstanceRequest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;


public final class SdkConversionUtils {

    private SdkConversionUtils() {
        throw new UnsupportedOperationException("Instantiation is forbidden.");
    }

    public static SdkVMWareInstance convertInstance(VCloud vCloud, Organization organization, VM vm) {
        SdkVMWareInstance sdkInstance = new SdkVMWareInstance();

        sdkInstance.setInstanceId(vm.getVmId());
        sdkInstance.setTenant(organization.getTenantAlias());
        sdkInstance.setRegion(vCloud.getRegionAlias());
        sdkInstance.setState(vm.getStatus());

        return sdkInstance;
    }

    public static SdkInstances convertToInstances(VCloud vCloud, Organization organization, VApp vApp, VDC vdc, RunInstanceRequest request) {
        List<SdkInstance> vmWareInstances = new ArrayList<>();
        VmwareShape vmwareShape = vCloud.resolveShapeByName(request.getShape());
        for (VMModel model : vApp.getVms()) {
            if (model.getName().equals(request.getInstanceName())) {
                SdkVMWareInstance sdkInstance = new SdkVMWareInstance();
                sdkInstance.setInstanceId(model.getId());
                sdkInstance.setTenant(organization.getTenantAlias());
                sdkInstance.setRegion(vCloud.getRegionAlias());
                sdkInstance.setState(SdkInstanceState.STARTING);
                sdkInstance.setInstanceName(request.getInstanceName());
                sdkInstance.setDiskSize(vmwareShape.getDiskSizeMb());
                sdkInstance.setVdc(vdc.getName());
                sdkInstance.setCpuCount(vmwareShape.getCpuCount());
                sdkInstance.setMemoryMb((int) vmwareShape.getMemorySizeMb());
                sdkInstance.setInstanceType(request.getShape());
                sdkInstance.setCreationDateTimestamp(System.currentTimeMillis());
                sdkInstance.setDiskInfos(Collections.emptyList());
                vmWareInstances.add(sdkInstance);
            }
        }
        return new SdkInstances(vmWareInstances);
    }

    public static SdkVolume convertToVolume(Disk disk) {
        SdkVolume sdkVolume = new SdkVolume();
        sdkVolume.setVolumeId(disk.getVmId());
        sdkVolume.setVolumeName(disk.getName());
        sdkVolume.setSizeLabel(disk.getSizeInGB() + " GB");
        sdkVolume.setInstanceId(disk.getVmWareVMId());
        sdkVolume.setState(disk.isAttached()
                ? DiskState.IN_USE.getStateString()
                : DiskState.AVAILABLE.getStateString());
        return sdkVolume;
    }
}
