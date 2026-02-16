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
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.VmwareShape;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.network.service.HostnameService;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.SdkConversionUtils;
import io.maestro3.sdk.internal.util.StringUtils;
import io.maestro3.sdk.v3.core.ActionType;
import io.maestro3.sdk.v3.model.instance.SdkInstances;
import io.maestro3.sdk.v3.request.instance.RunInstanceRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;


@Component("VmWareRunInstanceHandler")
public class VmWareRunInstanceHandler extends AbstractVmWareActionHandler<RunInstanceRequest, SdkInstances> {

    private IVirtualizationService virtualizationService;
    private IVmwareRegionRepository vCloudRepository;
    private IVDCRepository vdcRepository;
    private IVmWareTenantRepository organizationRepository;
    private HostnameService hostnameService;

    @Autowired
    public VmWareRunInstanceHandler(IVirtualizationService virtualizationService, IVmwareRegionRepository vCloudRepository,
                                    IVmWareTenantRepository organizationRepository, IVDCRepository vdcRepository,
                                    HostnameService hostnameService) {
        super(RunInstanceRequest.class, ActionType.RUN_INSTANCE);
        this.virtualizationService = virtualizationService;
        this.vdcRepository = vdcRepository;
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.hostnameService = hostnameService;
    }

    @Override
    protected SdkInstances handlePayload(ActionType action, RunInstanceRequest request) {
        String region = request.getRegion();
        VCloud vCloud = vCloudRepository.findByAliasInCloud(region);
        String tenant = request.getTenantName();
        Organization organization = organizationRepository.findByTenantAliasAndRegionIdInCloud(tenant, vCloud.getId());
        if (organization == null) {
            throw new ReadableAgentException("Tenant " + tenant + " is not found in the region " + region);
        }
        List<VmwareShape> allowedShapes = vCloud.getAllowedShapes();
        if (allowedShapes != null) {
            VmwareShape vmwareShape = vCloud.resolveShapeByName(request.getShape());
            if (vmwareShape == null) {
                throw new ReadableAgentException("Shape " + request.getShape() + " is not allowed for tenant " + tenant);
            }
        }
        String customHostname = null;
        if (request.getAdditionalData() != null && request.getAdditionalData().containsKey("hostname")) {
            customHostname = request.getAdditionalData().get("hostname");
        }

        String bookingId = bookCustomHostname(customHostname, organization, vCloud);

        VApp vApp;
        try {
            vApp = virtualizationService.run(vCloud, organization, request);
        } catch (Exception e) {
            if (bookingId != null) {
                LOG.info("VM creation failed, canceling hostname booking '{}'", bookingId);
                hostnameService.cancelHostnameBooking(bookingId);
            }
            throw e;
        }

        confirmBooking(request, bookingId, vApp, customHostname);

        VDC vdc = vdcRepository.findByUrlAndCloudId(organization.getDefaultVdcHref(), vCloud.getId());
        return SdkConversionUtils.convertToInstances(vCloud, organization, vApp, vdc, request);
    }

    private void confirmBooking(RunInstanceRequest request, String bookingId, VApp vApp, String customHostname) {
        if (bookingId != null && vApp.getVms() != null && !vApp.getVms().isEmpty()) {
            String vmId = vApp.getVms().size() == 1
                    ? vApp.getVms()
                        .getFirst()
                        .getId()
                    : vApp.getVms()
                        .stream()
                        .filter(vm -> vm.getName().equals(request.getInstanceName()))
                        .findFirst()
                        .orElseThrow(() -> new ReadableAgentException("Failed to find vm with name %s in vApp %s"
                                .formatted(request.getInstanceName(), vApp.getName())))
                        .getId();
            try {
                hostnameService.confirmHostnameBooking(bookingId, vmId);
                LOG.info("Confirmed hostname '{}' for VM '{}'", customHostname, vmId);
            } catch (Exception e) {
                LOG.error("Failed to confirm hostname booking '{}' for VM '{}': {}",
                        bookingId, vmId, e.getMessage());
            }
        } else if (bookingId != null) {
            LOG.warn("No VMs in VApp, canceling hostname booking '{}'", bookingId);
            hostnameService.cancelHostnameBooking(bookingId);
        }
    }

    private String bookCustomHostname(String customHostname, Organization organization, VCloud vCloud) {
        String bookingId = null;
        if (StringUtils.isNotBlank(customHostname)) {
            try {
                bookingId = hostnameService.bookHostname(
                        customHostname,
                        organization.getId(),
                        vCloud.getId(),
                        organization.getTenantDnsZone()
                );
                LOG.info("Booked hostname '{}' with booking ID '{}' for VM creation",
                        customHostname, bookingId);
            } catch (Exception e) {
                LOG.error("Failed to book hostname '{}': {}", customHostname, e.getMessage());
                throw new ReadableAgentException(
                        "Failed to book hostname '" + customHostname + "': " + e.getMessage());
            }
        }
        return bookingId;
    }
}
