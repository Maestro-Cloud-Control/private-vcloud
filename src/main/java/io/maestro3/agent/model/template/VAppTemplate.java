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

package io.maestro3.agent.model.template;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;


@Document(collection = "VAppTemplate")
public class VAppTemplate {

    @Id
    private String id;
    private String vmwareId;
    private String organizationId;
    private String cloudId;
    private String catalogId;
    private String catalogName;
    private String name;
    private String alias;
    private String href;
    private String vmHref;
    private String networkName;
    private Date dateCreated;
    private TemplateState state;
    private boolean isPublic;

    public VAppTemplate() {
        //json
    }

    public String getAlias() {
        return alias;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getCatalogId() {
        return catalogId;
    }

    public void setCatalogId(String catalogId) {
        this.catalogId = catalogId;
    }

    public String getCatalogName() {
        return catalogName;
    }

    public String getName() {
        return name;
    }

    public String getHref() {
        return href;
    }

    public String getVmwareId() {
        return vmwareId;
    }

    public void setVmwareId(String vmwareId) {
        this.vmwareId = vmwareId;
    }

    public void setCatalogName(String catalogName) {
        this.catalogName = catalogName;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setHref(String href) {
        this.href = href;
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

    public String getVmHref() {
        return vmHref;
    }

    public void setVmHref(String vmHref) {
        this.vmHref = vmHref;
    }

    public boolean isPublic() {
        return isPublic;
    }

    public void setPublic(boolean aPublic) {
        isPublic = aPublic;
    }

    public Date getDateCreated() {
        return dateCreated;
    }

    public void setDateCreated(Date dateCreated) {
        this.dateCreated = dateCreated;
    }

    public String getNetworkName() {
        return networkName;
    }

    public void setNetworkName(String networkName) {
        this.networkName = networkName;
    }

    public TemplateState getState() {
        return state;
    }

    public void setState(TemplateState state) {
        this.state = state;
    }


    @Override
    public String toString() {
        return "VAppTemplate{" +
            "id='" + id + '\'' +
            ", vmwareId='" + vmwareId + '\'' +
            ", organizationId='" + organizationId + '\'' +
            ", cloudId='" + cloudId + '\'' +
            ", catalogId='" + catalogId + '\'' +
            ", catalogName='" + catalogName + '\'' +
            ", name='" + name + '\'' +
            ", alias='" + alias + '\'' +
            ", href='" + href + '\'' +
            ", vmHref='" + vmHref + '\'' +
            ", networkName='" + networkName + '\'' +
            ", dateCreated=" + dateCreated +
            ", state=" + state +
            ", isPublic=" + isPublic +
            '}';
    }
}
