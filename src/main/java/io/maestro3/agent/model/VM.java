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

package io.maestro3.agent.model;

import io.maestro3.agent.model.base.IPrivateInstance;
import io.maestro3.agent.model.base.ResourceWthTags;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;
import java.util.List;
import java.util.Objects;


@Document(collection = "VM")
@CompoundIndex(name = "vm_unique_idx", def = "{'organizationId': 1, 'cloudId': 1, 'vmId': 1}", unique = true)
public class VM extends ResourceWthTags implements IPrivateInstance {

    @Id
    private String id;
    private String vmId;
    private String name;
    private String vAppId;
    private String organizationId;
    private String cloudId;
    private String url;
    private String osType;
    private String vdc;
    private List<DiskModel> attachedDisks;
    private int cpu;
    private int memory;
    private String virtualCpuType;
    private Date createdDate;
    private Date updatedDate;
    private SdkInstanceState status;
    private String ipAddress;
    private String dnsAddress;
    private String description;
    private boolean isWaitingOperationEnd;
    private int lostCount;
    private boolean instanceRunSuccess;
    private boolean our;
    private String groupIdentifier;
    private String customHostname;

    public VM() {
        //json
    }

    public int getLostCount() {
        return lostCount;
    }

    public void setLostCount(int lostCount) {
        this.lostCount = lostCount;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getVdc() {
        return vdc;
    }

    public void setVdc(String vdc) {
        this.vdc = vdc;
    }

    public List<DiskModel> getAttachedDisks() {
        return attachedDisks;
    }

    public void setAttachedDisks(List<DiskModel> attachedDisks) {
        this.attachedDisks = attachedDisks;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDnsAddress() {
        return dnsAddress;
    }

    public void setDnsAddress(String dnsAddress) {
        this.dnsAddress = dnsAddress;
    }

    public String getVmId() {
        return vmId;
    }

    public void setVmId(String vmId) {
        this.vmId = vmId;
    }

    public String getvAppId() {
        return vAppId;
    }

    public void setvAppId(String vAppId) {
        this.vAppId = vAppId;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getOsType() {
        return osType;
    }

    public void setOsType(String osType) {
        this.osType = osType;
    }

    public int getCpu() {
        return cpu;
    }

    public void setCpu(int cpu) {
        this.cpu = cpu;
    }

    public int getMemory() {
        return memory;
    }

    public void setMemory(int memory) {
        this.memory = memory;
    }

    public String getVirtualCpuType() {
        return virtualCpuType;
    }

    public void setVirtualCpuType(String virtualCpuType) {
        this.virtualCpuType = virtualCpuType;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }

    public SdkInstanceState getStatus() {
        return status;
    }

    public void setStatus(SdkInstanceState status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
    }

    public String getCloudId() {
        return cloudId;
    }

    public void setCloudId(String cloudId) {
        this.cloudId = cloudId;
    }

    public Date getUpdatedDate() {
        return updatedDate;
    }

    public void setUpdatedDate(Date updatedDate) {
        this.updatedDate = updatedDate;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public boolean isWaitingOperationEnd() {
        return isWaitingOperationEnd;
    }

    public void setWaitingOperationEnd(boolean waitingOperationEnd) {
        isWaitingOperationEnd = waitingOperationEnd;
    }

    @Override
    public long getStartTime() {
        return createdDate.getTime();
    }

    @Override
    public boolean isInstanceRunSuccess() {
        return instanceRunSuccess;
    }

    @Override
    public void setInstanceRunSuccess(boolean instanceRunSuccess) {
        this.instanceRunSuccess = instanceRunSuccess;
    }

    @Override
    public boolean isOur() {
        return our;
    }

    @Override
    public void setOur(boolean our) {
        this.our = our;
    }

    public String getGroupIdentifier() {
        return groupIdentifier;
    }

    public void setGroupIdentifier(String groupIdentifier) {
        this.groupIdentifier = groupIdentifier;
    }

    public String getCustomHostname() {
        return customHostname;
    }

    public void setCustomHostname(String customHostname) {
        this.customHostname = customHostname;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        VM vm = (VM) o;
        return cpu == vm.cpu &&
            memory == vm.memory &&
            Objects.equals(vmId, vm.vmId) &&
            Objects.equals(name, vm.name) &&
            Objects.equals(vAppId, vm.vAppId) &&
            Objects.equals(organizationId, vm.organizationId) &&
            Objects.equals(cloudId, vm.cloudId) &&
            Objects.equals(url, vm.url) &&
            Objects.equals(osType, vm.osType) &&
            Objects.equals(virtualCpuType, vm.virtualCpuType) &&
            Objects.equals(createdDate, vm.createdDate) &&
            status == vm.status &&
            Objects.equals(description, vm.description);
    }

    @Override
    public int hashCode() {
        return Objects.hash(vmId, name, vAppId, organizationId, cloudId, url, osType, cpu, memory, virtualCpuType, createdDate, status, description);
    }
}
