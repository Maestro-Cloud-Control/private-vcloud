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

package io.maestro3.agent.scheduler;

import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.dao.IVMHostnameRepository;
import io.maestro3.agent.network.model.HostnameStatus;
import io.maestro3.agent.network.model.VMHostnameMapping;
import io.maestro3.agent.network.service.HostnameService;
import io.maestro3.sdk.internal.util.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;


/**
 * Scheduler that cleans up orphaned DNS records.
 * Runs periodically to find DNS records for VMs that no longer exist and releases them.
 */
@Component
public class DnsRecordCleaner extends AbstractScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(DnsRecordCleaner.class);
    private static final long MIN_DNS_RECORD_AGE_MINUTES = 3;

    private final IVmwareRegionRepository vCloudRepository;
    private final IVmWareTenantRepository organizationRepository;
    private final IVMRepository vmRepository;
    private final IVMHostnameRepository hostnameRepository;
    private final HostnameService hostnameService;

    @Autowired
    public DnsRecordCleaner(IVmwareRegionRepository vCloudRepository,
                            IVmWareTenantRepository organizationRepository,
                            IVMRepository vmRepository,
                            IVMHostnameRepository hostnameRepository,
                            HostnameService hostnameService) {
        super(PrivateCloudType.VMWARE, true);
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.vmRepository = vmRepository;
        this.hostnameRepository = hostnameRepository;
        this.hostnameService = hostnameService;
    }

    @Override
    public String getScheduleTitle() {
        return "Cleaning orphaned DNS records";
    }

    @Scheduled(fixedRate = 120000) // every 2 minutes
    public void executeSchedule() {
        super.executeSchedule();
    }

    @Override
    public void execute() {
        start("Beginning to clean orphaned DNS records");

        Map<String, VCloud> clouds = vCloudRepository.findAllRegionsForCloud().stream()
                .collect(Collectors.toMap(VCloud::getId, Function.identity()));

        List<Organization> organizations = organizationRepository.findAllInCloud().stream()
                .filter(this::isOrganizationAvailable)
                .toList();

        for (Organization organization : organizations) {
            processOrganization(organization);
        }

        end("Orphaned DNS records were cleaned");
    }

    private boolean isOrganizationAvailable(Organization organization) {
        if (organization.isSkipHealthCheck() || organization.getTenantState().equals(TenantState.AVAILABLE)) {
            return true;
        }
        LOG.debug("Organization {} skipped because its state is not AVAILABLE", organization.getOrganizationName());
        return false;
    }

    private void processOrganization(Organization organization) {
        if (StringUtils.isBlank(organization.getTenantDnsZone())) {
            LOGGER.debug("Skipping DNS record cleanup for organization {} because tenant DNS zone is blank",
                    organization.getOrganizationId());
            return;
        }

        try {
            List<VMHostnameMapping> hostnameMappings = hostnameRepository.findByTenantIdAndCloudId(
                    organization.getId(), organization.getRegionId())
                    .stream()
                    .filter(h -> h.getStatus() == HostnameStatus.ACTIVE)
                    .filter(this::isOldEnoughForCleanup)
                    .toList();

            if (hostnameMappings.isEmpty()) {
                LOGGER.debug("No hostname mappings found for organization {}", organization.getOrganizationId());
                return;
            }

            for (VMHostnameMapping mapping : hostnameMappings) {
                processHostnameMapping(organization, mapping);
            }
        } catch (Exception ex) {
            LOG.error("Failed to process DNS records cleanup for organization {}",
                    organization.getOrganizationName(), ex);
        }
    }

    private boolean isOldEnoughForCleanup(VMHostnameMapping mapping) {
        long createdTimestamp = mapping.getCreatedDate();
        if (createdTimestamp == 0) {
            return true;
        }
        Instant createdInstant = Instant.ofEpochMilli(createdTimestamp);
        Instant threshold = Instant.now().minus(MIN_DNS_RECORD_AGE_MINUTES, ChronoUnit.MINUTES);
        return createdInstant.isBefore(threshold);
    }

    private void processHostnameMapping(Organization organization, VMHostnameMapping mapping) {
        String vmId = mapping.getVmId();

        if (StringUtils.isBlank(vmId)) {
            LOGGER.warn("Hostname mapping {} has no vmId, skipping", mapping.getId());
            return;
        }

        try {
            VM existingVm = vmRepository.findByVmId(vmId);

            if (existingVm == null) {
                LOGGER.info("VM {} no longer exists, releasing DNS record for hostname {}",
                        vmId, mapping.getHostname());
                releaseDnsRecord(organization, mapping);
            } else {
                LOGGER.debug("VM {} still exists, keeping DNS record for hostname {}",
                        vmId, mapping.getHostname());
            }
        } catch (Exception ex) {
            LOGGER.error("Failed to check VM {} existence or release DNS record for hostname {}",
                    vmId, mapping.getHostname(), ex);
        }
    }

    private void releaseDnsRecord(Organization organization, VMHostnameMapping mapping) {
        try {
            hostnameService.deleteDnsForVm(
                    mapping.getVmId(),
                    mapping.getCurrentIpAddress(),
                    organization.getTenantDnsZone()
            );

            LOGGER.info("Successfully released DNS record for VM {}, hostname {}",
                    mapping.getVmId(), mapping.getHostname());
        } catch (Exception ex) {
            LOGGER.error("Failed to release DNS record for VM {} with hostname {} in zone {}",
                    mapping.getVmId(), mapping.getHostname(), organization.getTenantDnsZone(), ex);
        }
    }
}

