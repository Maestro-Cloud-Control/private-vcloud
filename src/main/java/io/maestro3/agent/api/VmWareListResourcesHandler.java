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

import io.maestro3.agent.dao.IVDCRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.SdkCloud;
import io.maestro3.sdk.v3.model.resource.SdkResource;
import io.maestro3.sdk.v3.model.resource.SdkVmwareResource;
import io.maestro3.sdk.v3.request.resource.ResourceRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;


@Component("VmWareListResourcesHandler")
public class VmWareListResourcesHandler extends AbstractVmWareActionHandler<ResourceRequest, List<SdkResource>> {

    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVDCRepository vdcRepository;

    @Autowired
    public VmWareListResourcesHandler(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository, IVDCRepository vdcRepository) {
        super(ResourceRequest.class, ActionType.LIST_RESOURCES);
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.vdcRepository = vdcRepository;
    }

    @Override
    protected List<SdkResource> handlePayload(ActionType action, ResourceRequest request) {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        String tenant = request.getTenantName();
        Organization organization =  organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        List<VDC> vdcs = vdcRepository.findByOrganizationIdAndCloudId(organization.getId(), vCloud.getId());

        List<SdkResource> resources = new ArrayList<>();

        for (VDC vdc : vdcs) {
            addResourcesToResult(region, tenant, resources, vdc.getvApps(), ApiConstants.VAPP_TYPE);
            addResourcesToResult(region, tenant, resources, vdc.getvAppTemplates(), ApiConstants.VAPP_TEMPLATE_TYPE);
            addResourcesToResult(region, tenant, resources, vdc.getNetworks(), ApiConstants.NETWORK_TYPE);
            addResourcesToResult(region, tenant, resources, vdc.getStorageProfiles(), ApiConstants.STORAGE_PROFILE_TYPE);

        }
        return resources;
    }

    private void addResourcesToResult(String region, String tenant, List<SdkResource> resources, List<? extends VDCResourceModel> vdcResourceModels, String vappType) {
        for (VDCResourceModel vApp : vdcResourceModels) {
            resources.add(new SdkVmwareResource()
                    .setId(vApp.getId())
                    .setCloud(SdkCloud.VMWARE)
                    .setTenant(tenant)
                    .setRegion(region)
                    .setService(ApiConstants.COMPUTE_SERVICE)
                    .setType(vappType));
        }
    }
}
