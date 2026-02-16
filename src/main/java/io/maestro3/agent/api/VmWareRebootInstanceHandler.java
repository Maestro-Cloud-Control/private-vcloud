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
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.request.instance.RebootInstanceRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;


@Component("VmWareRebootInstanceHandler")
public class VmWareRebootInstanceHandler extends AbstractInstanceActionHandler<RebootInstanceRequest> {

    @Autowired
    public VmWareRebootInstanceHandler(IVirtualizationService virtualizationService, IVMRepository vmRepository,
                                       IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository) {
        super(virtualizationService, vmRepository, vCloudRepository, organizationRepository, ActionType.REBOOT_INSTANCE,
            RebootInstanceRequest.class);
    }

    @Override
    protected void doAction(VCloud vCloud, Organization organization, VM vm) {
        virtualizationService.reboot(vCloud, organization, vm);
    }
}
