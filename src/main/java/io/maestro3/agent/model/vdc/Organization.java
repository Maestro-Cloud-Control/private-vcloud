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

import com.fasterxml.jackson.annotation.JsonInclude;
import io.maestro3.agent.model.base.BaseTenant;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.sdk.internal.util.StringUtils;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;


@Document(collection = "Tenants")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Organization extends BaseTenant {

    private String organizationName;
    private String organizationId;
    private String organizationHref;
    private String defaultVdcHref;
    private String defaultNetworkHref;
    private String defaultStoragePolicy;
    private List<OrganizationResourceModel> vdcs;
    private List<OrganizationResourceModel> catalogs;

    public Organization() {
        super(PrivateCloudType.VMWARE);
    }

    public String getOrganizationId() {
        if (StringUtils.isNotBlank(organizationId)) {
            return organizationId;
        }
        if (StringUtils.isNotBlank(organizationHref)) {
            String[] hrefParts = organizationHref.split("/");
            organizationId = hrefParts[hrefParts.length - 1];
            return organizationId;
        }
        return null;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
    }

    public String getDefaultStoragePolicy() {
        return defaultStoragePolicy;
    }

    public void setDefaultStoragePolicy(String defaultStoragePolicy) {
        this.defaultStoragePolicy = defaultStoragePolicy;
    }

    public String getOrganizationName() {
        return organizationName;
    }

    public void setOrganizationName(String organizationName) {
        this.organizationName = organizationName;
    }

    public String getOrganizationHref() {
        return organizationHref;
    }

    public void setOrganizationHref(String organizationHref) {
        this.organizationHref = organizationHref;
    }

    public String getDefaultVdcHref() {
        return defaultVdcHref;
    }

    public void setDefaultVdcHref(String defaultVdcHref) {
        this.defaultVdcHref = defaultVdcHref;
    }

    public String getDefaultNetworkHref() {
        return defaultNetworkHref;
    }

    public void setDefaultNetworkHref(String defaultNetworkHref) {
        this.defaultNetworkHref = defaultNetworkHref;
    }

    public List<OrganizationResourceModel> getVdcs() {
        return vdcs;
    }

    public void setVdcs(List<OrganizationResourceModel> vdcs) {
        this.vdcs = vdcs;
    }

    public List<OrganizationResourceModel> getCatalogs() {
        return catalogs;
    }

    public void setCatalogs(List<OrganizationResourceModel> catalogs) {
        this.catalogs = catalogs;
    }
}
