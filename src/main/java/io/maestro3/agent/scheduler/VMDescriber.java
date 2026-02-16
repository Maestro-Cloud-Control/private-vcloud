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

import io.maestro3.agent.cadf.ICadfAuditEventSender;
import io.maestro3.agent.dao.IDiskRepository;
import io.maestro3.agent.dao.IInstanceRunRecordDao;
import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVAppTemplateRepository;
import io.maestro3.agent.dao.IVDCRepository;
import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.DiskState;
import io.maestro3.agent.model.base.InstanceRunRecord;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vapp.VMModel;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.network.service.HostnameService;
import io.maestro3.agent.network.service.IDnsRecordService;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.CadfUtils;
import io.maestro3.agent.util.TagUtils;
import io.maestro3.agent.util.VMWareEventTypeActionMapping;
import io.maestro3.agent.util.VmWareInstanceStatusMapper;
import io.maestro3.cadf.ICadfAction;
import io.maestro3.cadf.model.CadfActions;
import io.maestro3.cadf.model.CadfAttachment;
import io.maestro3.cadf.model.CadfAuditEvent;
import io.maestro3.cadf.model.CadfMeasurement;
import io.maestro3.cadf.model.CadfResource;
import io.maestro3.cadf.model.CadfTag;
import io.maestro3.sdk.internal.util.StringUtils;
import io.maestro3.sdk.v3.model.audit.AuditEventGroupType;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import org.bson.types.ObjectId;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class VMDescriber extends AbstractScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(VMDescriber.class);
    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVAppRepository vAppRepository;
    private IVMRepository vmRepository;
    private IVDCRepository vdcRepository;
    private IVirtualizationService virtualizationService;
    private IVAppTemplateRepository vAppTemplateRepository;
    private ICadfAuditEventSender auditEventSender;
    private IInstanceRunRecordDao runRecordDao;
    private IDiskRepository diskRepository;
    private IDnsRecordService dnsRecordService;
    private HostnameService hostnameService;

    @Autowired
    public VMDescriber(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                       IVAppRepository vAppRepository, IVMRepository vmRepository, IVirtualizationService virtualizationService,
                       IVAppTemplateRepository vAppTemplateRepository, ICadfAuditEventSender auditEventSender,
                       IVDCRepository vdcRepository, IInstanceRunRecordDao runRecordDao, IDiskRepository diskRepository,
                       IDnsRecordService dnsRecordService, HostnameService hostnameService) {
        super(PrivateCloudType.VMWARE, true);
        this.vCloudRepository = vCloudRepository;
        this.diskRepository = diskRepository;
        this.vdcRepository = vdcRepository;
        this.runRecordDao = runRecordDao;
        this.organizationRepository = organizationRepository;
        this.vAppRepository = vAppRepository;
        this.vmRepository = vmRepository;
        this.virtualizationService = virtualizationService;
        this.vAppTemplateRepository = vAppTemplateRepository;
        this.auditEventSender = auditEventSender;
        this.dnsRecordService = dnsRecordService;
        this.hostnameService = hostnameService;
    }

    @Override
    public String getScheduleTitle() {
        return "Updating VM resources";
    }

    @Scheduled(cron = "${cron.update.vm}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public void execute() {
        start("Beginning to update VMs");
        Map<String, VCloud> clouds = vCloudRepository.findAllRegionsForCloud().stream()
                .collect(Collectors.toMap(VCloud::getId, Function.identity()));
        List<Organization> allInCloud = organizationRepository.findAllInCloud();

        Map<String, Organization> availableOrganizations = new HashMap<>();
        Map<String, Organization> allOrganizations = new HashMap<>();
        allInCloud.forEach(organization -> {
            if (organization.isSkipHealthCheck() || organization.getTenantState().equals(TenantState.AVAILABLE)) {
                availableOrganizations.put(organization.getId(), organization);
                return;
            }
            LOG.debug("Organization {} skipped because it state is not AVAILABLE", organization.getOrganizationName());
            allOrganizations.put(organization.getId(), organization);
        });
        Map<String, VAppTemplate> templateMap = vAppTemplateRepository.findAll().stream()
                .collect(Collectors.toMap(VAppTemplate::getId, Function.identity()));
        Map<String, VM> existingVMs = vmRepository.findAll().stream()
                .collect(Collectors.toMap(VMDescriber::buildVmKey, Function.identity()));
        for (Organization organization : availableOrganizations.values()) {
            Map<String, VDC> vAppHrefToVdc = new HashMap<>();
            vdcRepository.findByOrganizationId(organization.getId())
                    .forEach(vdc -> vdc.getvApps()
                            .forEach(r -> vAppHrefToVdc.put(r.getUrl(), vdc)));
            Map<String, VApp> vAppMap = vAppRepository.findByOrganizationIdAndCloudId(organization.getId(), organization.getRegionId()).stream()
                    .collect(Collectors.toMap(VMDescriber::buildVAppKey, Function.identity()));
            List<VApp> vAppsFromProvider = virtualizationService.listVAppsRecords(clouds.get(organization.getRegionId()), organization);
            vAppMap = processVApps(clouds.get(organization.getRegionId()), organization, vAppsFromProvider, vAppMap);
            for (VApp vApp : vAppMap.values()) {
                //TODO: think about replacing with iterator
                for (int i = 0; i < vApp.getVms().size(); ) {
                    VMModel vm = vApp.getVms().get(i);
                    try {
                        VDC vdc = vAppHrefToVdc.get(vApp.getUrl());
                        VM vmFromProvider = virtualizationService.describe(clouds.get(organization.getRegionId()),
                                organization, vApp, vdc, vm.getUrl());
                        VM vmFromRepository = existingVMs.get(buildVmKey(vdc.getCloudId(), vm.getUrl()));
                        if (Objects.isNull(vmFromRepository) && Objects.isNull(vmFromProvider)) {
                            //possible when vm is not created
                            i += 1;
                            continue;
                        }
                        if (Objects.isNull(vmFromRepository)) {
                            if (vApp.isOur() || organization.isDescribeAllInstances()) {
                                vmFromProvider.setUpdatedDate(new Date());
                                // Populate groupIdentifier from vApp
                                if (StringUtils.isNotBlank(vApp.getGroupIdentifier())) {
                                    vmFromProvider.setGroupIdentifier(vApp.getGroupIdentifier());
                                }
                                if (vApp.isOur() && vmFromProvider.getStatus() == SdkInstanceState.RUNNING) {
                                    runRecordDao.save(new InstanceRunRecord(organization.getRegionId(), organization.getId(),
                                            vApp.getvAppTemplateId(), System.currentTimeMillis() - vApp.getDateCreated().getTime()));
                                    vmFromProvider.setInstanceRunSuccess(true);
                                }
                                vmFromProvider = createDnsRecordIfNeeded(organization, vmFromProvider);
                                vmRepository.upsertByVmId(vmFromProvider);
                                generateAuditEventInternally(clouds.get(organization.getRegionId()), organization,
                                        vmFromProvider, null, templateMap.get(vApp.getvAppTemplateId()), vApp);
                            }
                            i += 1;
                            continue;
                        }
                        if (Objects.isNull(vmFromProvider)) {
                            vmRepository.delete(vmFromRepository);
                            deleteDnsRecordIfNeeded(organization, vmFromRepository);
                            vApp.getVms().remove(vm);
                            vAppRepository.save(vApp);
                            existingVMs.remove(buildVmKey(vmFromRepository.getCloudId(), vmFromRepository.getUrl()));
                            generateAuditEventInternally(clouds.get(organization.getRegionId()), organization,
                                    null, vmFromRepository, templateMap.get(vApp.getvAppTemplateId()), vApp);
                            i += 1;
                            continue;
                        }
                        if (isNeedToCreateDnsRecord(vmFromRepository, vmFromProvider, organization)) {
                            vmFromProvider = createDnsRecordIfNeeded(organization, vmFromProvider);
                            vmRepository.updateDnsRecord(vmFromProvider.getVmId(), vmFromProvider.getDnsAddress());
                        }
                        if (vmFromRepository.isWaitingOperationEnd() && VmWareInstanceStatusMapper.isPossibleState(vmFromProvider.getStatus(), vmFromRepository.getStatus())
                                || !vmFromRepository.isWaitingOperationEnd() && !vmFromRepository.equals(vmFromProvider)) {
                            vmFromProvider.setInstanceRunSuccess(vmFromRepository.isInstanceRunSuccess());
                            if (vmFromRepository.isOur() && !vmFromRepository.isInstanceRunSuccess() && vmFromProvider.getStatus() == SdkInstanceState.RUNNING) {
                                runRecordDao.save(new InstanceRunRecord(organization.getRegionId(), organization.getId(),
                                        vApp.getvAppTemplateId(), System.currentTimeMillis() - vmFromRepository.getStartTime()));
                                vmFromProvider.setInstanceRunSuccess(true);
                            }
                            vmRepository.updateFromProvider(
                                    vmFromRepository.getVmId(),
                                    vmFromProvider.getStatus(),
                                    vmFromProvider.getIpAddress(),
                                    vmFromProvider.getCpu(),
                                    vmFromProvider.getMemory(),
                                    vmFromProvider.getAttachedDisks(),
                                    new Date(),
                                    vmFromProvider.isInstanceRunSuccess()
                            );
                            generateAuditEventInternally(clouds.get(organization.getRegionId()), organization,
                                    vmFromProvider, vmFromRepository, templateMap.get(vApp.getvAppTemplateId()), vApp);
                            existingVMs.remove(buildVmKey(vmFromRepository.getCloudId(), vmFromRepository.getUrl()));
                            i += 1;
                            continue;
                        }

                        if (isVolumeChanged(vmFromProvider, vmFromRepository)) {
                            generateAuditEventInternally(clouds.get(organization.getRegionId()), organization,
                                    vmFromProvider, vmFromRepository, templateMap.get(vApp.getvAppTemplateId()), CadfActions.configure(), vApp);
                            vmRepository.updateTagsAndDisks(
                                    vmFromRepository.getVmId(),
                                    vmFromProvider.getTags(),
                                    vmFromProvider.getAttachedDisks(),
                                    new Date()
                            );
                        }
                        if (TagUtils.isTagsChanged(vmFromProvider, vmFromRepository)) {
                            generateAuditEventInternally(clouds.get(organization.getRegionId()), organization,
                                    vmFromProvider, vmFromRepository, templateMap.get(vApp.getvAppTemplateId()), CadfActions.configure(), vApp);
                            vmRepository.updateTagsAndDisks(
                                    vmFromRepository.getVmId(),
                                    vmFromProvider.getTags(),
                                    vmFromProvider.getAttachedDisks(),
                                    new Date()
                            );
                        }
                        if (vmFromRepository.getLostCount() != 0) {
                            vmRepository.updateLostCount(vmFromRepository.getVmId(), 0, new Date());
                        }
                        existingVMs.remove(buildVmKey(vmFromRepository.getCloudId(), vmFromRepository.getUrl()));
                        i += 1;
                    } catch (Exception ex) {
                        LOGGER.error("Failed to process VM {} reason: {}", vApp.getVms().get(i).getId(), ex.getMessage());
                        processLostInstance(vm, existingVMs, vApp.getCloudId());
                        i += 1;
                    }
                }
            }
            for (VM nonExistingVM : existingVMs.values()) {
                if (nonExistingVM.getOrganizationId().equals(organization.getId())) {
                    vmRepository.delete(nonExistingVM);
                    generateAuditEventInternally(clouds.get(organization.getRegionId()), organization,
                            null, nonExistingVM, templateMap.get(nonExistingVM.getvAppId()), null);
                }
            }
        }
        end("VMs were updated");
    }

    private void deleteDnsRecordIfNeeded(Organization organization, VM vmFromRepository) {
        if (StringUtils.isBlank(organization.getTenantDnsZone())) {
            LOGGER.debug("Skipping DNS record deletion for VM {} in organization {} because tenant DNS zone is blank",
                    vmFromRepository.getVmId(), organization.getOrganizationId());
            return;
        }
        try {
            LOGGER.info("Deleting DNS record for VM {} in organization {}",
                    vmFromRepository.getVmId(), organization.getOrganizationId());

            hostnameService.deleteDnsForVm(
                    vmFromRepository.getVmId(),
                    vmFromRepository.getIpAddress(),
                    organization.getTenantDnsZone()
            );

            LOGGER.info("Deleted DNS record for VM {}", vmFromRepository.getVmId());
        } catch (Exception ex) {
            LOG.error("Failed to delete DNS record for VM {} with IP {} in zone {}",
                    vmFromRepository.getVmId(), vmFromRepository.getIpAddress(),
                    organization.getTenantDnsZone(), ex);
        }
    }

    private VM createDnsRecordIfNeeded(Organization organization,
                                       VM vmFromProvider) {
        if (StringUtils.isBlank(organization.getTenantDnsZone())) {
            LOGGER.debug("Skipping DNS record creation for VM {} in organization {} because tenant DNS zone is blank", vmFromProvider.getVmId(), organization.getOrganizationId());
            return vmFromProvider;
        }
        if (StringUtils.isBlank(vmFromProvider.getIpAddress())) {
            LOGGER.debug("Skipping DNS record creation for VM {} in organization {} because VM IP address is blank", vmFromProvider.getVmId(), organization.getOrganizationId());
            return vmFromProvider;
        }

        try {
            LOGGER.info("Creating DNS record for VM {} in organization {}: ip='{}'",
                    vmFromProvider.getVmId(), organization.getOrganizationId(), vmFromProvider.getIpAddress());

            String dnsAddress = hostnameService.createDnsForVm(
                    vmFromProvider.getVmId(),
                    vmFromProvider.getIpAddress(),
                    organization.getTenantDnsZone()
            );

            if (StringUtils.isNotBlank(dnsAddress)) {
                vmFromProvider.setDnsAddress(dnsAddress);

                // Store custom hostname in VM if available
                hostnameService.getHostnameByVmId(vmFromProvider.getVmId())
                        .ifPresent(mapping -> vmFromProvider.setCustomHostname(mapping.getHostname()));

                LOGGER.info("Created DNS record for VM {}: dns='{}'",
                        vmFromProvider.getVmId(), dnsAddress);
            }
        } catch (Exception ex) {
            LOG.error("Failed to create DNS record for VM {} with IP {} in zone {}",
                    vmFromProvider.getVmId(), vmFromProvider.getIpAddress(),
                    organization.getTenantDnsZone(), ex);
        }

        return vmFromProvider;
    }

    private boolean isNeedToCreateDnsRecord(VM vmFromRepository, VM vmFromProvider, Organization organization) {
        boolean needToCreate = StringUtils.isBlank(vmFromRepository.getDnsAddress())
                && StringUtils.isNotBlank(organization.getTenantDnsZone())
                && StringUtils.isNotBlank(vmFromProvider.getIpAddress());
        if (needToCreate) {
            LOGGER.info("DNS record is required for VM {} in organization {}: currentDnsAddress='{}', ip='{}', zone='{}'", vmFromProvider.getVmId(), organization.getOrganizationId(), vmFromRepository.getDnsAddress(), vmFromProvider.getIpAddress(), organization.getTenantDnsZone());
        } else {
            LOGGER.debug("DNS record is not required for VM {} in organization {}: currentDnsAddress='{}', ip='{}', zone='{}'", vmFromProvider.getVmId(), organization.getOrganizationId(), vmFromRepository.getDnsAddress(), vmFromProvider.getIpAddress(), organization.getTenantDnsZone());
        }
        return needToCreate;
    }

    private static String buildVAppKey(VApp vApp) {
        return vApp.getCloudId() + vApp.getvAppId();
    }

    private static String buildVmKey(VM vm) {
        return buildVmKey(vm.getCloudId(), vm.getUrl());
    }

    private static String buildVmKey(String region, String url) {
        return region + url;
    }

    private boolean isVolumeChanged(VM vmFromProvider, VM vmFromRepository) {
        Map<String, Integer> attachedDisksFromProvider = vmFromProvider.getAttachedDisks().stream()
                .collect(Collectors.toMap(DiskModel::getDiskName, DiskModel::getSizeInGb));
        Map<String, Integer> attachedDisksFromRepo = vmFromRepository.getAttachedDisks().stream()
                .collect(Collectors.toMap(DiskModel::getDiskName, DiskModel::getSizeInGb));

        if (attachedDisksFromRepo.size() != attachedDisksFromProvider.size()) {
            return true;
        }
        for (Map.Entry<String, Integer> entry : attachedDisksFromProvider.entrySet()) {
            Integer diskSizeByName = attachedDisksFromRepo.get(entry.getKey());
            if (diskSizeByName == null || !Objects.equals(diskSizeByName, entry.getValue())) {
                return true;
            }
        }
        for (Map.Entry<String, Integer> entry : attachedDisksFromRepo.entrySet()) {
            Integer diskSizeByName = attachedDisksFromProvider.get(entry.getKey());
            if (diskSizeByName == null || !Objects.equals(diskSizeByName, entry.getValue())) {
                return true;
            }
        }
        return false;
    }

    private void processLostInstance(VMModel vm, Map<String, VM> existingVMs, String cloudId) {
        VM vmFromRepository = existingVMs.get(buildVmKey(cloudId, vm.getUrl()));
        if (vmFromRepository != null) {
            vmRepository.updateLostCount(vmFromRepository.getVmId(), vmFromRepository.getLostCount() + 1, new Date());
            existingVMs.remove(buildVmKey(cloudId, vmFromRepository.getUrl()));
        }
    }


    private void generateAuditEventInternally(VCloud region,
                                              Organization tenant,
                                              VM vmFromProvider,
                                              VM vmFromRepository,
                                              VAppTemplate template,
                                              VApp vApp) {

        ICadfAction action = VMWareEventTypeActionMapping.getActionByStateAndPreviousState(
                vmFromProvider != null ? vmFromProvider.getStatus() : null,
                vmFromRepository != null ? vmFromRepository.getStatus() : null);
        if (Objects.isNull(action) || vmFromRepository == null && vmFromProvider == null) {
            return;
        }

        generateAuditEventInternally(region, tenant, vmFromProvider, vmFromRepository, template, action, vApp);
    }

    private void generateAuditEventInternally(VCloud region,
                                              Organization tenant,
                                              VM vmFromProvider,
                                              VM vmFromRepository,
                                              VAppTemplate template,
                                              ICadfAction action,
                                              VApp vApp) {
        String instanceId = vmFromProvider != null ? vmFromProvider.getVmId() : vmFromRepository.getVmId();

        processInstanceVolumeAuditIfNecessary(region, tenant, vmFromProvider, vmFromRepository, instanceId);
        Date date = DateTime.now().withZone(DateTimeZone.UTC).toDate();

        String actionId = new ObjectId().toHexString();
        CadfResource target = CadfUtils.createInstanceTarget(instanceId);
        List<CadfTag> tags = CadfUtils.prepareCadfTags(vmFromProvider != null ? vmFromProvider : vmFromRepository);

        List<CadfMeasurement> measurements = CadfUtils.resolveInstanceMeasurements(vmFromProvider == null ? vmFromRepository : vmFromProvider);
        List<CadfAttachment> attachments = CadfUtils.resolveInstanceAttachments(action,
                region, tenant, vmFromProvider, vmFromRepository, template, vApp);
        CadfAuditEvent auditEvent = CadfUtils.generateCadfAuditEvent(
                action, date, actionId, target, measurements, attachments, tags);

        auditEventSender.sendCadfAuditEvent(auditEvent, Arrays.asList(AuditEventGroupType.BILLING_AUDIT, AuditEventGroupType.INSTANCE_DATA, AuditEventGroupType.NATIVE_AUDIT));
    }

    private void processInstanceVolumeAuditIfNecessary(VCloud region, Organization tenant, VM vmFromProvider,
                                                       VM vmFromRepository, String instanceId) {
        if (vmFromRepository == null) {
            return;
        }
        Map<String, DiskModel> disksFromProvider = mapDiskById(vmFromProvider);
        Map<String, DiskModel> disksFromRepo = mapDiskById(vmFromRepository);

        for (DiskModel providerDisk : disksFromProvider.values()) {
            DiskModel dbDisk = disksFromRepo.remove(getDiskId(providerDisk));
            if (dbDisk == null) {
                updateDbStateAndSendEvent(region, tenant, vmFromRepository, instanceId, providerDisk, dbDisk, CadfActions.attach(), DiskState.IN_USE);
                continue;
            }
            if (dbDisk.getSizeInGb() != providerDisk.getSizeInGb()) {
                updateDbStateAndSendEvent(region, tenant, vmFromRepository, instanceId, providerDisk, dbDisk,
                        CadfActions.update(), DiskState.IN_USE);
            }
        }
        for (DiskModel detachedDisk : disksFromRepo.values()) {
            updateDbStateAndSendEvent(region, tenant, vmFromRepository, instanceId, detachedDisk, detachedDisk,
                    detachedDisk.getNamedDiskId() != null ? CadfActions.detach() : CadfActions.delete(), DiskState.AVAILABLE);
        }
    }

    private void updateDbStateAndSendEvent(VCloud region, Organization tenant, VM vmFromRepository, String instanceId,
                                           DiskModel providerDisk, DiskModel dbDisk, ICadfAction action, DiskState state) {
        String maestroId = null;
        if (providerDisk.getNamedDiskId() != null) {
            if (action.equals(CadfActions.attach())) {
                Disk diskFromDb = diskRepository.findByVmId(providerDisk.getNamedDiskId());
                maestroId = diskFromDb != null ? diskFromDb.getMaestroId() : null;
            }
            Disk describedDisk = virtualizationService.describeDisk(region, tenant, providerDisk.getDiskHref());
            if (describedDisk != null) {
                describedDisk.setMaestroId(maestroId);
                if (!CadfActions.detach().equals(action)) {
                    describedDisk.setVmWareVMId(vmFromRepository.getVmId());
                }
                diskRepository.save(describedDisk);
            }
        }
        CadfAuditEvent cadfAuditEvent = generateVolumeEvent(region, tenant, providerDisk, dbDisk, instanceId, maestroId, action, state);
        if (cadfAuditEvent != null) {
            auditEventSender.sendCadfAuditEvent(cadfAuditEvent, Collections.singletonList(AuditEventGroupType.VOLUME_DATA));
        }
    }

    private Map<String, DiskModel> mapDiskById(VM vm) {
        if (vm == null) {
            return new HashMap<>();
        }
        return vm.getAttachedDisks().stream()
                .collect(Collectors.toMap(this::getDiskId,
                        Function.identity()));
    }

    private String getDiskId(DiskModel model) {
        return model.getDiskAttachId() != null
                ? model.getDiskAttachId()
                : model.getNamedDiskId();
    }

    private Map<String, VApp> processVApps(VCloud cloud, Organization organization, List<VApp> modelsFromProvider,
                                           Map<String, VApp> vAppsFromDb) {
        for (VApp vAppModel : modelsFromProvider) {
            try {
                vAppModel.setCloudId(cloud.getId());
                VApp vApp = vAppsFromDb.get(buildVAppKey(vAppModel));
                if (vApp == null) {
                    vApp = virtualizationService.describeVApp(cloud, organization, vAppModel.getUrl());
                    vAppRepository.save(vApp);
                    vAppsFromDb.put(buildVAppKey(vApp), vApp);
                }
            } catch (Exception ex) {
                LOGGER.error("Failed to update vApp {} reason: {}", vAppModel.getId(), ex.getMessage());
            }
        }
        return vAppsFromDb;
    }


    private CadfAuditEvent generateVolumeEvent(VCloud cloud, Organization organization, DiskModel registeredDisk,
                                               DiskModel diskFromProvider, String instanceId, String maestroDiskId, ICadfAction action, DiskState state) {
        if (action == null) {
            return null;
        }

        DiskModel diskModel = diskFromProvider != null ? diskFromProvider : registeredDisk;
        List<CadfAttachment> attachments = CadfUtils.resolveVolumeAttachments(cloud, organization, diskModel, instanceId, maestroDiskId, state);
        List<CadfMeasurement> measurements = CadfUtils.resolveVolumeMeasurements(diskModel.getSizeInGb());

        Date date = DateTime.now().withZone(DateTimeZone.UTC).toDate();

        CadfResource target = CadfUtils.createVolumeTarget(getDiskId(diskModel));
        String actionId = new ObjectId().toHexString();

        return CadfUtils.generateCadfAuditEvent(action, date, actionId, target, measurements, attachments);
    }
}
