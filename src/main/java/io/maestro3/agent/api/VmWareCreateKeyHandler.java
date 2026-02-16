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

import io.maestro3.agent.dao.ISshKeyPairDao;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.SshKeyPair;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.SdkCloud;
import io.maestro3.sdk.v3.model.instance.SdkKeyPair;
import io.maestro3.sdk.v3.request.ssh.AddKeyRequest;
import io.maestro3.sdk.v3.request.ssh.DeleteKeyRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;


@Component("VmWareCreateKeyHandler")
public class VmWareCreateKeyHandler extends AbstractVmWareActionHandler<AddKeyRequest, SdkKeyPair> {

    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private ISshKeyPairDao keyPairDao;

    @Autowired
    public VmWareCreateKeyHandler(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                                  ISshKeyPairDao keyPairDao) {
        super(AddKeyRequest.class, ActionType.ADD_KEY);
        this.keyPairDao = keyPairDao;
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
    }

    @Override
    protected SdkKeyPair handlePayload(ActionType action, AddKeyRequest request) {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        if (vCloud == null) {
            throw new ReadableAgentException("Region is not found by the alias " + region);
        }
        String tenant = request.getTenantName();
        Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        if (organization == null) {
            throw new ReadableAgentException("Tenant is not found by the alias " + tenant);
        }
        SshKeyPair keyPair = new SshKeyPair();
        keyPair.setCloud(PrivateCloudType.VMWARE);
        keyPair.setName(request.getName());
        keyPair.setPublicPart(request.getPublicKey());
        keyPair.setRegion(region);
        keyPair.setTenant(tenant);
        keyPairDao.save(keyPair);
        SdkKeyPair result = new SdkKeyPair();
        result.setCloud(SdkCloud.VMWARE);
        result.setRegion(region);
        result.setPublicPart(request.getPublicKey());
        result.setTenant(tenant);
        return result;
    }
}
