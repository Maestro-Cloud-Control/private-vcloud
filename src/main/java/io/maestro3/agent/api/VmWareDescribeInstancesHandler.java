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
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.util.SdkConversionUtils;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.instance.SdkInstance;
import io.maestro3.sdk.v3.model.instance.SdkInstances;
import io.maestro3.sdk.v3.request.instance.DescribeInstanceRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;


@Component("VmWareDescribeInstancesHandler")
public class VmWareDescribeInstancesHandler extends AbstractVmWareActionHandler<DescribeInstanceRequest, SdkInstances> {

    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVMRepository vmRepository;

    @Autowired
    public VmWareDescribeInstancesHandler(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository, IVMRepository vmRepository) {
        super(DescribeInstanceRequest.class, ActionType.DESCRIBE_INSTANCE);
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.vmRepository = vmRepository;
    }

    @Override
    protected SdkInstances handlePayload(ActionType action, DescribeInstanceRequest request) {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        String tenant = request.getTenantName();
        Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        List<VM> vms = vmRepository.findByOrganizationIdAndCloudId(organization.getId(), vCloud.getId());
        List<SdkInstance> sdkInstances = new ArrayList<>();
        vms.forEach(vm -> sdkInstances.add(SdkConversionUtils.convertInstance(vCloud, organization, vm)));
        return new SdkInstances(sdkInstances);
    }
}
