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

package io.maestro3.agent.api;

import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.SdkConversionUtils;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.instance.SdkVolume;
import io.maestro3.sdk.v3.request.volume.CreateVolumeRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;


@Component("VmWareCreateVolumeHandler")
public class VmWareCreateVolumeHandler extends AbstractVmWareActionHandler<CreateVolumeRequest, List<SdkVolume>> {

    private IVirtualizationService virtualizationService;
    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;

    @Autowired
    public VmWareCreateVolumeHandler(IVirtualizationService virtualizationService,
                                     IVmwareRegionRepository vCloudRepository,
                                     IVmWareTenantRepository organizationRepository) {
        super(CreateVolumeRequest.class, ActionType.CREATE_VOLUME);
        this.virtualizationService = virtualizationService;
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
    }

    @Override
    protected List<SdkVolume> handlePayload(ActionType action, CreateVolumeRequest request) throws InterruptedException {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        String tenant = request.getTenantName();
        Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        Disk disk = virtualizationService.createDisk(vCloud, organization, request);
        return Collections.singletonList(SdkConversionUtils.convertToVolume(disk));
    }
}
