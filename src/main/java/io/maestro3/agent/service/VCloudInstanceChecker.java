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

package io.maestro3.agent.service;

import io.maestro3.agent.cadf.ICadfAuditEventSender;
import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVAppTemplateRepository;
import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.util.CadfUtils;
import io.maestro3.agent.util.VMWareEventTypeActionMapping;
import io.maestro3.sdk.v3.model.audit.AuditEventGroupType;
import io.maestro3.sdk.v3.model.instance.SdkInstance;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import io.maestro3.cadf.ICadfAction;
import io.maestro3.cadf.model.CadfActions;
import io.maestro3.cadf.model.CadfAttachment;
import io.maestro3.cadf.model.CadfAuditEvent;
import io.maestro3.cadf.model.CadfMeasurement;
import io.maestro3.cadf.model.CadfResource;
import io.maestro3.cadf.model.CadfTag;
import org.apache.commons.lang3.tuple.Pair;
import org.bson.types.ObjectId;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;


@Service
public class VCloudInstanceChecker extends AbstractInstanceChecker<Organization, VCloud, VM> {
    private final static long FIVE_MIN_IN_MILLIS = 5 * 60 * 1000L;

    private IVMRepository vmRepository;
    private IVAppTemplateRepository vAppTemplateRepository;
    private IVAppRepository vAppRepository;

    @Autowired
    public VCloudInstanceChecker(IVMRepository vmRepository, ICadfAuditEventSender eventSender,
                                 IVAppTemplateRepository vAppTemplateRepository,
                                 IVAppRepository vAppRepository) {
        super(PrivateCloudType.VMWARE, eventSender);
        this.vmRepository = vmRepository;
        this.vAppRepository = vAppRepository;
        this.vAppTemplateRepository = vAppTemplateRepository;
    }

    @Override
    protected List<String> getUniqueIdKeys(VM vm) {
        return Collections.singletonList(vm.getVmId());
    }

    @Override
    protected void processNewInstances(Organization tenant, VCloud region, List<Pair<VM, SdkInstance>> newInstances) {
        Map<String, VAppTemplate> templateMap = vAppTemplateRepository.findAll().stream()
            .collect(Collectors.toMap(VAppTemplate::getId, Function.identity()));
        Map<String, VApp> vAppMap = new HashMap<>();
        for (Pair<VM, SdkInstance> newInstance : newInstances) {
            VM vm = newInstance.getKey();
            generateAuditEventInternally(region, tenant, vm, null,
                templateMap.get(vm.getvAppId()), CadfActions.discover(),
                vAppMap.computeIfAbsent(vm.getvAppId(), (id) -> vAppRepository.findById(id).orElse(null)));
        }
    }

    @Override
    protected void processTerminatedInstances(Organization tenant, VCloud region, List<Pair<VM, SdkInstance>> newInstances) {
        for (Pair<VM, SdkInstance> terminatedInstance : newInstances) {
            SdkInstance sdkInstance = terminatedInstance.getRight();
            long currentTimeMillis = System.currentTimeMillis();
            if (sdkInstance.getCreationDateTimestamp() != 0
                && sdkInstance.getCreationDateTimestamp() + FIVE_MIN_IN_MILLIS > currentTimeMillis) {
                continue;
            }
            VM terminatedVm = new VM();
            terminatedVm.setName(sdkInstance.getInstanceName());
            terminatedVm.setStatus(SdkInstanceState.TERMINATED);
            terminatedVm.setId(sdkInstance.getInstanceId());
            terminatedVm.setCloudId(region.getId());
            terminatedVm.setOrganizationId(tenant.getId());
            terminatedVm.setVmId(sdkInstance.getInstanceId());
            terminatedVm.setCreatedDate(sdkInstance.getCreationDateTimestamp() != 0 ? new Date(sdkInstance.getCreationDateTimestamp()) : new Date());
            terminatedVm.setUpdatedDate(new Date());
            terminatedVm.setCpu(sdkInstance.getCpuCount());
            terminatedVm.setMemory(sdkInstance.getMemoryMb());
            generateAuditEventInternally(region, tenant, null, terminatedVm, null, CadfActions.delete(), null);
        }
    }

    @Override
    protected void processStateChangedInstances(Organization tenant, VCloud region, List<Pair<VM, SdkInstance>> newInstances) {
        Map<String, VAppTemplate> templateMap = vAppTemplateRepository.findAll().stream()
            .collect(Collectors.toMap(VAppTemplate::getId, Function.identity()));
        Map<String, VApp> vAppMap = new HashMap<>();
        for (Pair<VM, SdkInstance> changedInstance : newInstances) {
            SdkInstance prevStateSdkInstance = changedInstance.getRight();
            VM actualStateVm = changedInstance.getLeft();
            if (actualStateVm.getStatus().isTransitive()) {
                continue;
            }
            VM prevStateVm = new VM();
            prevStateVm.setName(prevStateSdkInstance.getInstanceName());
            prevStateVm.setStatus(prevStateSdkInstance.getState());
            prevStateVm.setId(prevStateSdkInstance.getInstanceId());
            prevStateVm.setCloudId(region.getId());
            prevStateVm.setOrganizationId(tenant.getId());
            prevStateVm.setCreatedDate(prevStateSdkInstance.getCreationDateTimestamp() != 0 ? new Date(prevStateSdkInstance.getCreationDateTimestamp()) : new Date());
            prevStateVm.setUpdatedDate(new Date());
            prevStateVm.setCpu(prevStateSdkInstance.getCpuCount());
            prevStateVm.setMemory(prevStateSdkInstance.getMemoryMb());
            prevStateVm.setVmId(prevStateSdkInstance.getInstanceId());
            ICadfAction action = resolveAuditAction(actualStateVm, prevStateVm);
            if (action == null) {
                action = getPossibleActionFromState(actualStateVm.getStatus());
                if (action == null) {
                    continue;
                }
            }
            generateAuditEventInternally(region, tenant, actualStateVm, prevStateVm,
                templateMap.get(actualStateVm.getvAppId()), action,
                vAppMap.computeIfAbsent(actualStateVm.getvAppId(), (id) -> vAppRepository.findById(id).orElse(null)));
        }
    }


    @Override
    protected void processConfigChangedInstances(Organization tenant, VCloud region, List<Pair<VM, SdkInstance>> newInstances) {
        // TODO: 27.07.2021 check instance configuration cpu/ram/storage/volumes/tags and publish CadfActions.configure() if needed
    }

    @Override
    protected boolean isVmStatusChanged(SdkInstance sdkInstance, VM actualVm) {
        return actualVm.getStatus() != sdkInstance.getState();
    }

    @Override
    protected Map<String, VM> getVmsFromDb(Organization tenant, VCloud region) {
        return vmRepository.findByOrganizationIdAndCloudId(tenant.getId(), region.getId()).stream()
            .collect(Collectors.toMap(VM::getVmId, Function.identity()));
    }

    private ICadfAction resolveAuditAction(VM vmFromProvider,
                                           VM vmFromRepository) {

        return VMWareEventTypeActionMapping.getActionByStateAndPreviousState(
            vmFromProvider != null ? vmFromProvider.getStatus() : null,
            vmFromRepository != null ? vmFromRepository.getStatus() : null);
    }

    private void generateAuditEventInternally(VCloud region,
                                              Organization tenant,
                                              VM vmFromProvider,
                                              VM vmFromRepository,
                                              VAppTemplate template,
                                              ICadfAction action,
                                              VApp vApp) {
        Date date = DateTime.now().withZone(DateTimeZone.UTC).toDate();

        String actionId = new ObjectId().toHexString();
        VM resource = vmFromProvider != null ? vmFromProvider : vmFromRepository;
        CadfResource target = CadfUtils.createInstanceTarget(resource.getVmId());
        List<CadfTag> tags = CadfUtils.prepareCadfTags(resource);

        List<CadfMeasurement> measurements = CadfUtils.resolveInstanceMeasurements(resource);
        List<CadfAttachment> attachments = CadfUtils.resolveInstanceAttachments(action,
            region, tenant, vmFromProvider, vmFromRepository, template, vApp);
        CadfAuditEvent auditEvent = CadfUtils.generateCadfAuditEvent(
            action, date, actionId, target, measurements, attachments, tags);

        auditEventSender.sendCadfAuditEvent(auditEvent, Arrays.asList(AuditEventGroupType.BILLING_AUDIT, AuditEventGroupType.INSTANCE_DATA, AuditEventGroupType.NATIVE_AUDIT));
    }
}
