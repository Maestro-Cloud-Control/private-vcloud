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
 */

package io.maestro3.agent.dao.impl;

import io.maestro3.agent.dao.IVMRepositoryCustom;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.ResourceTag;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.Date;
import java.util.List;

public class IVMRepositoryImpl implements IVMRepositoryCustom {

    private final MongoTemplate template;

    @Autowired
    public IVMRepositoryImpl(MongoTemplate template) {
        this.template = template;
    }

    @Override
    public void updateDnsRecord(String vmId, String dnsAddress) {
        Query query = Query.query(Criteria.where("vmId").is(vmId));
        Update update = new Update().set("dnsAddress", dnsAddress);
        template.updateFirst(query, update, VM.class);
    }

    @Override
    public VM upsertByVmId(VM vm) {
        Query query = Query.query(Criteria.where("vmId").is(vm.getVmId()));

        Update update = new Update()
            // Fields set only on insert (immutable)
            .setOnInsert("vmId", vm.getVmId())
            .setOnInsert("name", vm.getName())
            .setOnInsert("vAppId", vm.getvAppId())
            .setOnInsert("organizationId", vm.getOrganizationId())
            .setOnInsert("cloudId", vm.getCloudId())
            .setOnInsert("url", vm.getUrl())
            .setOnInsert("createdDate", vm.getCreatedDate())
            .setOnInsert("our", vm.isOur())
            .setOnInsert("groupIdentifier", vm.getGroupIdentifier())
            // Fields always updated
            .set("osType", vm.getOsType())
            .set("vdc", vm.getVdc())
            .set("attachedDisks", vm.getAttachedDisks())
            .set("cpu", vm.getCpu())
            .set("memory", vm.getMemory())
            .set("virtualCpuType", vm.getVirtualCpuType())
            .set("updatedDate", vm.getUpdatedDate())
            .set("status", vm.getStatus())
            .set("ipAddress", vm.getIpAddress())
            .set("dnsAddress", vm.getDnsAddress())
            .set("description", vm.getDescription())
            .set("waitingOperationEnd", vm.isWaitingOperationEnd())
            .set("lostCount", vm.getLostCount())
            .set("instanceRunSuccess", vm.isInstanceRunSuccess())
            .set("customHostname", vm.getCustomHostname())
            .set("tags", vm.getTags());

        FindAndModifyOptions options = FindAndModifyOptions.options()
            .upsert(true)
            .returnNew(true);

        return template.findAndModify(query, update, options, VM.class);
    }

    @Override
    public void updateStatus(String vmId, SdkInstanceState status, Date updatedDate, boolean waitingOperationEnd) {
        Query query = Query.query(Criteria.where("vmId").is(vmId));
        Update update = new Update()
            .set("status", status)
            .set("updatedDate", updatedDate)
            .set("waitingOperationEnd", waitingOperationEnd);
        template.updateFirst(query, update, VM.class);
    }

    @Override
    public void updateLostCount(String vmId, int lostCount, Date updatedDate) {
        Query query = Query.query(Criteria.where("vmId").is(vmId));
        Update update = new Update()
            .set("lostCount", lostCount)
            .set("updatedDate", updatedDate);
        template.updateFirst(query, update, VM.class);
    }

    @Override
    public void updateTagsAndDisks(String vmId, List<ResourceTag> tags, List<DiskModel> disks, Date updatedDate) {
        Query query = Query.query(Criteria.where("vmId").is(vmId));
        Update update = new Update()
            .set("tags", tags)
            .set("attachedDisks", disks)
            .set("updatedDate", updatedDate)
            .set("lostCount", 0);
        template.updateFirst(query, update, VM.class);
    }

    @Override
    public void updateFromProvider(String vmId, SdkInstanceState status, String ipAddress,
                                   int cpu, int memory, List<DiskModel> attachedDisks,
                                   Date updatedDate, boolean instanceRunSuccess) {
        Query query = Query.query(Criteria.where("vmId").is(vmId));
        Update update = new Update()
            .set("status", status)
            .set("ipAddress", ipAddress)
            .set("cpu", cpu)
            .set("memory", memory)
            .set("attachedDisks", attachedDisks)
            .set("updatedDate", updatedDate)
            .set("instanceRunSuccess", instanceRunSuccess)
            .set("waitingOperationEnd", false)
            .set("lostCount", 0);
        template.updateFirst(query, update, VM.class);
    }
}
