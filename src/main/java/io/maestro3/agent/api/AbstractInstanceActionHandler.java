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
import io.maestro3.agent.util.SdkConversionUtils;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.instance.SdkInstances;
import io.maestro3.sdk.v3.request.instance.InstanceActionRequest;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Collections;
import java.util.Objects;


public abstract class AbstractInstanceActionHandler<T extends InstanceActionRequest>
    extends AbstractVmWareActionHandler<T, SdkInstances> {

    private IVMRepository vmRepository;
    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    protected IVirtualizationService virtualizationService;

    @Autowired
    public AbstractInstanceActionHandler(IVirtualizationService virtualizationService, IVMRepository vmRepository,
                                         IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                                         ActionType actionType,
                                         Class<T> requestClass) {
        super(requestClass, actionType);
        this.virtualizationService = virtualizationService;
        this.vmRepository = vmRepository;
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
    }

    protected abstract void doAction(VCloud vCloud, Organization organization, VM vm);

    @Override
    protected SdkInstances handlePayload(ActionType action, T request) {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        String tenant = request.getTenantName();
        Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        VM vm = vmRepository.findByVmId(request.getInstanceId());
        if (Objects.isNull(vm)) {
            throw new ReadableAgentException("VM with id: " + request.getInstanceId() + " was not found");
        }
        doAction(vCloud, organization, vm);
        return new SdkInstances(Collections.singletonList(SdkConversionUtils.convertInstance(vCloud, organization, vm)));
    }

}
