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

import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.request.instance.TerminateInstanceRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;


@Component("VmWareTerminateInstanceHandler")
public class VmWareTerminateInstanceHandler extends AbstractInstanceActionHandler<TerminateInstanceRequest> {

    private IVAppRepository vAppRepository;

    @Autowired
    public VmWareTerminateInstanceHandler(IVirtualizationService virtualizationService, IVMRepository vmRepository,
                                          IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository, IVAppRepository vAppRepository) {
        super(virtualizationService, vmRepository, vCloudRepository, organizationRepository, ActionType.TERMINATE_INSTANCE,
            TerminateInstanceRequest.class);
        this.vAppRepository = vAppRepository;
    }

    @Override
    protected void doAction(VCloud vCloud, Organization organization, VM vm) {
        virtualizationService.terminate(vCloud, organization, vm);
        VApp vApp = vAppRepository.findById(vm.getvAppId()).orElseThrow();
        vApp.getVms().removeIf(vmModel -> vmModel.getUrl().equals(vm.getUrl()));
        vAppRepository.save(vApp);
    }
}
