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

package io.maestro3.agent.model.vapp;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;


@Document(collection = "VApp")
@CompoundIndex(unique = true, def = "{'vAppId': 1,'organizationId' : 1}")
@CompoundIndex(def = "{'organizationId': 1, 'cloudId': 1, 'groupIdentifier': 1}")
public class VApp {

    @Id
    private String id;
    private String description;
    private String name;
    private String vAppTemplateId;
    private String vAppId;
    private String url;
    private String organizationId;
    private String cloudId;
    private Date dateCreated;
    private boolean isOur;
    private String requestedShape;
    private String groupIdentifier;
    private List<VMModel> vms = new ArrayList<>();

    public VApp() {
    }

    public VApp(String description, String name, String vAppTemplateId, String vAppId, String url, String organizationId, String cloudId, Date dateCreated, boolean isOur, List<VMModel> vms) {
        this.description = description;
        this.name = name;
        this.vAppTemplateId = vAppTemplateId;
        this.vAppId = vAppId;
        this.url = url;
        this.organizationId = organizationId;
        this.cloudId = cloudId;
        this.dateCreated = dateCreated;
        this.isOur = isOur;
        this.vms = vms;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getRequestedShape() {
        return requestedShape;
    }

    public void setRequestedShape(String requestedShape) {
        this.requestedShape = requestedShape;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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

    public String getvAppId() {
        return vAppId;
    }

    public void setvAppId(String vAppId) {
        this.vAppId = vAppId;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
    }

    public Date getDateCreated() {
        return dateCreated;
    }

    public void setDateCreated(Date dateCreated) {
        this.dateCreated = dateCreated;
    }

    public List<VMModel> getVms() {
        return vms;
    }

    public void setVms(List<VMModel> vms) {
        this.vms = vms;
    }

    public String getCloudId() {
        return cloudId;
    }

    public void setCloudId(String cloudId) {
        this.cloudId = cloudId;
    }

    public String getvAppTemplateId() {
        return vAppTemplateId;
    }

    public void setvAppTemplateId(String vAppTemplateId) {
        this.vAppTemplateId = vAppTemplateId;
    }

    public boolean isOur() {
        return isOur;
    }

    public void setOur(boolean our) {
        isOur = our;
    }

    public String getGroupIdentifier() {
        return groupIdentifier;
    }

    public void setGroupIdentifier(String groupIdentifier) {
        this.groupIdentifier = groupIdentifier;
    }
}
