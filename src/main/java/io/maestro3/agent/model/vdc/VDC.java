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

package io.maestro3.agent.model.vdc;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;


@Document(collection = "VDC")
public class VDC {

    @Id
    private String id;
    private String vmwareId;
    private String name;
    private String url;
    private String organizationId;
    private String cloudId;
    private boolean enabled;
    private List<VDCResourceModel> vAppTemplates;
    private List<VDCResourceModel> vApps;
    private List<VDCResourceModel> disks;
    private List<VDCNetworkModel> networks;
    private List<VDCResourceModel> storageProfiles;

    public VDC() {
        //json
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getVmwareId() {
        return vmwareId;
    }

    public void setVmwareId(String vmwareId) {
        this.vmwareId = vmwareId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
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

    public List<VDCResourceModel> getvAppTemplates() {
        return vAppTemplates;
    }

    public void setvAppTemplates(List<VDCResourceModel> vAppTemplates) {
        this.vAppTemplates = vAppTemplates;
    }

    public List<VDCResourceModel> getvApps() {
        return vApps;
    }

    public void setvApps(List<VDCResourceModel> vApps) {
        this.vApps = vApps;
    }

    public List<VDCResourceModel> getStorageProfiles() {
        return storageProfiles;
    }

    public void setStorageProfile(List<VDCResourceModel> storageProfiles) {
        this.storageProfiles = storageProfiles;
    }

    public List<VDCNetworkModel> getNetworks() {
        return networks;
    }

    public void setNetworks(List<VDCNetworkModel> networks) {
        this.networks = networks;
    }

    public List<VDCResourceModel> getDisks() {
        return disks;
    }

    public void setDisks(List<VDCResourceModel> disks) {
        this.disks = disks;
    }
}
