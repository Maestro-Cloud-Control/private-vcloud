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

import io.maestro3.agent.cadf.ICadfAuditEventSender;
import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.CadfUtils;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.SdkCloud;
import io.maestro3.sdk.v3.model.audit.AuditEventGroupType;
import io.maestro3.sdk.v3.request.volume.AttachVolumeRequest;
import io.maestro3.cadf.model.CadfAuditEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;


@Component("VmWareAttachVolumeHandler")
public class VmWareAttachVolumeHandler extends AbstractVmWareActionHandler<AttachVolumeRequest, Void> {

    private IVirtualizationService virtualizationService;
    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVMRepository vmRepository;
    private ICadfAuditEventSender sender;

    @Autowired
    public VmWareAttachVolumeHandler(IVirtualizationService virtualizationService, IVmwareRegionRepository vCloudRepository,
                                     IVmWareTenantRepository organizationRepository, IVMRepository vmRepository,
                                     ICadfAuditEventSender sender) {
        super(AttachVolumeRequest.class, ActionType.ATTACH_VOLUME);
        this.virtualizationService = virtualizationService;
        this.sender = sender;
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.vmRepository = vmRepository;
    }

    @Override
    protected Void handlePayload(ActionType action, AttachVolumeRequest request) {
        try {
            String region = request.getRegion();
            VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
            String tenant = request.getTenantName();
            Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
            VM vm = vmRepository.findByVmId(request.getInstanceId());
            if (vm == null) {
                throw new ReadableAgentException("Instance with id: " + request.getInstanceId() + " was not found");
            }
            virtualizationService.attachDisk(vCloud, organization, vm, request);
            return null;
        } catch (Exception ex) {
            CadfAuditEvent cadfAuditEvent = CadfUtils.generateVolumeErrorAuditEvent(request.getTenantName(), request.getRegion(),
                request.getVolumeId(), SdkCloud.VMWARE);
            sender.sendCadfAuditEvent(cadfAuditEvent, Collections.singletonList(AuditEventGroupType.VOLUME_DATA));
            throw ex;
        }
    }
}
