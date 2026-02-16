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

import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.TagUtils;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import io.maestro3.sdk.v3.model.instance.SdkResourceTagDto;
import io.maestro3.sdk.v3.request.tag.DeleteTagsRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;


@Component("VmWareDeleteTagsHandler")
public class VmWareDeleteTagsHandler extends AbstractVmWareActionHandler<DeleteTagsRequest, List<SdkResourceTagDto>> {

    private IVMRepository vmRepository;
    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVirtualizationService virtualizationService;

    @Autowired
    public VmWareDeleteTagsHandler(IVirtualizationService virtualizationService, IVmwareRegionRepository vCloudRepository,
                                   IVmWareTenantRepository organizationRepository, IVMRepository vmRepository) {
        super(DeleteTagsRequest.class, ActionType.DELETE_TAGS);
        this.virtualizationService = virtualizationService;
        this.vmRepository = vmRepository;
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
    }

    @Override
    protected List<SdkResourceTagDto> handlePayload(ActionType action, DeleteTagsRequest request) {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        String tenant = request.getTenantName();
        Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        VM vm = vmRepository.findByVmId(request.getInstanceId());
        if (Objects.isNull(vm)) {
            throw new ReadableAgentException("Vm %s is not available for tags management yet.", request.getInstanceId());
        }
        if (vm.getStatus() == SdkInstanceState.STARTING) {
            throw new ReadableAgentException("Vm %s is in STARTING state. Tags cannot be changed.", request.getInstanceId());
        }
        Set<String> tagsKeys = TagUtils.extractTagKeys(request.getTags());
        TagUtils.removeTagsByKeys(vm, tagsKeys);
        virtualizationService.deleteVmTags(vCloud, organization, vm, tagsKeys);
        vmRepository.save(vm);
        return TagUtils.convertResourceTagToSdkResourceTagDto(vm.getTags());
    }
}
