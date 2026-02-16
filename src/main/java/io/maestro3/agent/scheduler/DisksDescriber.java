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
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.exception.RemoteServiceUnavailableException;
import io.maestro3.agent.model.base.DiskState;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.OrganizationResourceModel;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.agent.util.CadfUtils;
import io.maestro3.sdk.v3.model.audit.AuditEventGroupType;
import io.maestro3.cadf.ICadfAction;
import io.maestro3.cadf.model.CadfActions;
import io.maestro3.cadf.model.CadfAttachment;
import io.maestro3.cadf.model.CadfAuditEvent;
import io.maestro3.cadf.model.CadfMeasurement;
import io.maestro3.cadf.model.CadfResource;
import org.bson.types.ObjectId;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class DisksDescriber extends AbstractScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(DisksDescriber.class);
    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVirtualizationService virtualizationService;
    private ICadfAuditEventSender auditEventSender;
    private IDiskRepository diskRepository;


    @Autowired
    public DisksDescriber(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                          IVirtualizationService virtualizationService, ICadfAuditEventSender auditEventSender,
                          IDiskRepository diskRepository) {
        super(PrivateCloudType.VMWARE, true);
        this.vCloudRepository = vCloudRepository;
        this.diskRepository = diskRepository;
        this.organizationRepository = organizationRepository;
        this.virtualizationService = virtualizationService;
        this.auditEventSender = auditEventSender;
    }

    @Override
    public String getScheduleTitle() {
        return "Updating Disks resources";
    }

    @Scheduled(cron = "${cron.update.disks}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public void execute() {
        start("Beginning to update disks");
        Map<String, VCloud> clouds = vCloudRepository.findAllRegionsForCloud().stream().collect(Collectors.toMap(VCloud::getId, Function.identity()));
        Map<String, Map<String, Disk>> disks = diskRepository.findAll().stream()
            .filter(Objects::nonNull)
            .collect(Collectors.groupingBy(Disk::getOrganizationId, Collectors.toMap(Disk::getVmId, Function.identity())));
        List<Organization> organizations = organizationRepository.findAllInCloud().stream()
            .filter(organization -> {
                if (organization.isSkipHealthCheck() || organization.getTenantState().equals(TenantState.AVAILABLE)) {
                    return true;
                }
                LOG.debug("Organization {} skipped because it state is not AVAILABLE");
                return false;
            })
            .collect(Collectors.toList());

        for (Organization organization : organizations) {
            try {
                virtualizationService.populateWithResources(clouds.get(organization.getRegionId()), organization);

                List<OrganizationResourceModel> vdcModels = organization.getVdcs();
                Map<String, Disk> orgDisks = disks.getOrDefault(organization.getOrganizationId(), Collections.emptyMap());
                for (OrganizationResourceModel vdcModel : vdcModels) {
                    try {
                        String[] vdcParts = vdcModel.getUrl().split("/");
                        List<Disk> vdcDisks = virtualizationService.listDisks(clouds.get(organization.getRegionId()), organization,
                            vdcParts[vdcParts.length - 1]);
                        processDisks(clouds, orgDisks, organization, vdcDisks);
                    } catch (Exception ex) {
                        LOGGER.error("Failed to process VDC {} reason: {}", vdcModel.getUrl(), ex.getMessage());
                    }
                }
                for (Disk nonExistingDisk : orgDisks.values()) {
                    diskRepository.delete(nonExistingDisk);
                    CadfAuditEvent event = generateVolumeEvent(clouds.get(organization.getRegionId()), organization, nonExistingDisk, null);
                    if (event != null) {
                        auditEventSender.sendCadfAuditEvent(event, Collections.singletonList(AuditEventGroupType.VOLUME_DATA));
                    }
                }
            } catch (Exception ex) {
                LOG.error("Failed to update state for organization {}", organization.getOrganizationName());
            }
        }
        end("Disks were updated");
    }

    private void processDisks(Map<String, VCloud> clouds, Map<String, Disk> disks, Organization organization, List<Disk> vdcDisks) {
        for (Disk disk : vdcDisks) {
            try {
                Disk registeredDisk = disks.get(disk.getVmId());
                if (registeredDisk != null || disk.getAttachCount() != 0) {
                    disks.remove(disk.getVmId());
                    continue;
                }
                VCloud vCloud = clouds.get(organization.getRegionId());
                virtualizationService.updateStatus(clouds.get(organization.getRegionId()), organization, disk);
                if (disk.getVmWareVMId() != null) {
                    disks.remove(disk.getVmId());
                    continue;
                }
                diskRepository.save(disk);
                CadfAuditEvent event = generateVolumeEvent(vCloud, organization, registeredDisk, disk);
                if (event != null) {
                    auditEventSender.sendCadfAuditEvent(event, Collections.singletonList(AuditEventGroupType.VOLUME_DATA));
                }
                disks.remove(disk.getVmId());
            } catch (RemoteServiceUnavailableException ex) {
                LOGGER.error("Failed to update disk {} reason: {}", disk.getVmId(), ex.getMessage());
                disks.remove(disk.getVmId());
            } catch (Exception ex) {
                LOGGER.error("Failed to update disk {} reason: {}", disk.getVmId(), ex.getMessage());
            }
        }
    }

    private CadfAuditEvent generateVolumeEvent(VCloud cloud, Organization organization, Disk registeredDisk, Disk diskFromProvider) {
        ICadfAction action = getVolumeAction(registeredDisk, diskFromProvider);
        if (action == null) {
            return null;
        }

        Disk disk = diskFromProvider != null ? diskFromProvider : registeredDisk;
        List<CadfAttachment> attachments = CadfUtils.resolveVolumeAttachments(cloud, organization, disk, null, DiskState.AVAILABLE);
        List<CadfMeasurement> measurements = CadfUtils.resolveVolumeMeasurements(disk.getSizeInGB());

        Date date = DateTime.now().withZone(DateTimeZone.UTC).toDate();

        CadfResource target = CadfUtils.createVolumeTarget(diskFromProvider != null ? diskFromProvider.getVmId() : registeredDisk.getVmId());
        String actionId = new ObjectId().toHexString();

        return CadfUtils.generateCadfAuditEvent(action, date, actionId, target, measurements, attachments);
    }

    private ICadfAction getVolumeAction(Disk registeredDisk, Disk diskFromProvider) {
        if (registeredDisk == null && diskFromProvider == null) {
            return null;
        } else if (registeredDisk != null && diskFromProvider == null) {
            return CadfActions.delete(); //delete volume
        } else if (registeredDisk == null) {
            return diskFromProvider.getVmWareVMId() != null
                ? CadfActions.attach() // new volume was created and attached to vm
                : CadfActions.create();//crete new volume
        } else if (registeredDisk.getVmWareVMId() != null) {
            if (diskFromProvider.getVmWareVMId() == null) {
                return CadfActions.detach();//detach volume from vm
            } else if (!Objects.equals(registeredDisk.getVmWareVMId(), diskFromProvider.getVmWareVMId())) {
                return CadfActions.attach();//reattach volume from one vm to another
            } else {
                return getUpdateActionIfSizeChanged(registeredDisk, diskFromProvider);
            }
        } else if (diskFromProvider.getVmWareVMId() != null) {
            return CadfActions.attach();//attach volume to vm
        }
        return getUpdateActionIfSizeChanged(registeredDisk, diskFromProvider);
    }

    private ICadfAction getUpdateActionIfSizeChanged(Disk registeredDisk, Disk diskFromProvider) {
        return registeredDisk != null && diskFromProvider != null
            && registeredDisk.getSizeInGB() != diskFromProvider.getSizeInGB()
            ? CadfActions.update()
            : null;
    }
}
