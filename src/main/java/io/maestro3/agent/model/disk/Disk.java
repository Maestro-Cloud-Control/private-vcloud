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

package io.maestro3.agent.model.disk;

import io.maestro3.sdk.internal.util.StringUtils;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;


@Document(collection = "Disk")
public class Disk {

    @Id
    private String vmId;
    private String name;
    private String organizationId;
    private String cloudId;
    private String url;
    private VmWareDiskStatus status;
    private int sizeInGB;
    private String vmWareVMId;
    private String maestroId;
    private int attachCount;

    public int getAttachCount() {
        return attachCount;
    }

    public void setAttachCount(int attachCount) {
        this.attachCount = attachCount;
    }

    public String getMaestroId() {
        return maestroId;
    }

    public void setMaestroId(String maestroId) {
        this.maestroId = maestroId;
    }

    public VmWareDiskStatus getStatus() {
        return status;
    }

    public void setStatus(VmWareDiskStatus status) {
        this.status = status;
    }

    public String getVmId() {
        return vmId;
    }

    public void setVmId(String vmId) {
        this.vmId = vmId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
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

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public int getSizeInGB() {
        return sizeInGB;
    }

    public void setSizeInGB(int sizeInGB) {
        this.sizeInGB = sizeInGB;
    }

    public String getVmWareVMId() {
        return vmWareVMId;
    }

    public void setVmWareVMId(String vmWareVMId) {
        this.vmWareVMId = vmWareVMId;
    }

    public boolean isAttached() {
        return !StringUtils.isBlank(vmWareVMId);
    }
}
