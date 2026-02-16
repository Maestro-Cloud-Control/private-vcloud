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

package io.maestro3.agent.client;


public final class VCloudDirectorApiConstants {

    public static final String AUTHORIZATION_HEADER = "Authorization";
    public static final String ACCEPT_HEADER = "Accept";
    public static final String CONTENT_TYPE_HEADER = "Content-type";
    public static final String VCLOUD_AUTH_CONTEXT_HEADER = "X-VMWARE-VCLOUD-AUTH-CONTEXT";
    public static final String VCLOUD_TENANT_CONTEXT_HEADER = "X-VMWARE-VCLOUD-TENANT-CONTEXT";

    public static final String ACCEPT_HEADER_VALUE_FORMAT = "application/*;version=%s";

    public static final String CLOUD_AUTHORIZATION_TOKEN_HEADER = "x-vcloud-authorization";

    public static final String VAPP_TEMPLATE_INSTANTIAT_PARAMS_CONTENT_TYPE = "application/vnd.vmware.vcloud.instantiateVAppTemplateParams+xml";
    public static final String CREATE_DISC_PARAMS_CONTENT_TYPE = "application/vnd.vmware.vcloud.diskCreateParams+xml";
    public static final String DETACH_OR_ATTACH_DISK_PARAMS_CONTENT_TYPE = "application/vnd.vmware.vcloud.diskAttachOrDetachParams+xml";
    public static final String UNDEPLOY_PARAMS_CONTENT_TYPE = "application/vnd.vmware.vcloud.undeployVAppParams+xml; charset=ISO-8859-1";
    public static final String RECOMPOSE_VAPP_CONTENT_TYPE = "application/vnd.vmware.vcloud.recomposeVAppParams+xml";
    public static final String TAGS_METADATA_TYPE = "application/vnd.vmware.vcloud.metadata+xml";
    public static final String DELETE_TAGS_METADATA_TYPE = "application/vnd.vmware.vcloud.task+xml";
    public static final String RECONFIGURE_VM_METADATA_TYPE = "application/vnd.vmware.vcloud.vm+xml";

    public static final String VDC_RESOURCE_TYPE = "application/vnd.vmware.vcloud.vdc+xml";
    public static final String CATALOGUE_RESOURCE_TYPE = "application/vnd.vmware.vcloud.catalog+xml";
    public static final String VAPP_RESOURCE_TYPE = "application/vnd.vmware.vcloud.vApp+xml";
    public static final String VAPP_TEMPLATE_RESOURCE_TYPE = "application/vnd.vmware.vcloud.vAppTemplate+xml";
    public static final String DISK_RESOURCE_TYPE = "application/vnd.vmware.vcloud.disk+xml";

    public static final String ACTION_INSTANTIATE_VAPP_TEMPLATE = "/action/instantiateVAppTemplate";
    public static final String ACTION_RECOMPOSE_VAPP = "/action/recomposeVApp";
    public static final String CREATE_DISK = "/disk";
    public static final String ATTACH_DISK = "/disk/action/attach";
    public static final String DETACH_DISK = "/disk/action/detach";
    public static final String ATTACHED_VMS = "/attachedVms";
    public static final String ACTION_POWER_ON = "/power/action/powerOn";
    public static final String ACTION_UNDEPLOY = "/action/undeploy";
    public static final String ACTION_REBOOT = "/power/action/reboot";
    public static final String RECONFIGURE_VM = "/action/reconfigureVm";
    public static final String METADATA_TAGS = "/api/vApp/%s/metadata";
    public static final String DELETE_METADATA_TAGS = "/api/vApp/%s/metadata/%s";
    public static final String STORAGE_LIMIT_EXCEEDED = "The requested operation will exceed the VDC's storage quota";
    public static final String DISK_SIZE_NOT_ENOUGHT = "Expected disk capacity should be greater than equal";
    public static final String PERMISSION_ERROR = "Either you need some or all of the following rights";

    public static final String API_SESSION_ENDPOINT = "/api/sessions";
    public static final String API_VERSIONS_ENDPOINT = "/api/versions";
    public static final String API_SESSION_STATE_ENDPOINT = "/api/session";
    public static final String API_ORGANIZATIONS_ENDPOINT = "/api/org";
    public static final String LIST_VDC_ENDPOINT = "/api/query?type=orgVdc";
    public static final String LIST_DISKS_ENDPOINT = "/api/query?type=disk&format=records&filterEncoded=true&filter=(vdc==%s)&links=true";
    public static final String LIST_CATALOG_ENDPOINT = "/api/query?type=catalog&sortAsc=name";
    public static final String LIST_TEMPLATES_ENDPOINT = "/api/vAppTemplates/query";

    public static final String VAPPS_QUERY_ENDPOINT = "/api/vApps/query";

    public static final String FORCE_TRUE_PARAMETER = "?force=true";

    public static final String ID = "id";
    public static final String HREF = "href";
    public static final String NAME = "name";
    public static final String SIZE_MB = "sizeMb";
    public static final String ATTACHED_COUNT = "attachedVmCount";
    public static final String TYPE = "type";

    public static final Long BYTES_IN_GB = 1024 * 1024 * 1024L;
    public static final Long MB_IN_GB = 1024L;

    private VCloudDirectorApiConstants() {
    }
}
