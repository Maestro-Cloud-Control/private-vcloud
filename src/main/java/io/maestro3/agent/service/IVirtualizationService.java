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

import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.ResourceTag;
import io.maestro3.agent.model.catalogue.Catalog;
import io.maestro3.agent.model.catalogue.CatalogItemModel;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.disk.StorageProfile;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.sdk.v3.request.instance.RunInstanceRequest;
import io.maestro3.sdk.v3.request.volume.AttachVolumeRequest;
import io.maestro3.sdk.v3.request.volume.CreateAndAttachVolumeRequest;
import io.maestro3.sdk.v3.request.volume.CreateVolumeRequest;
import io.maestro3.sdk.v3.request.volume.DetachVolumeRequest;
import io.maestro3.sdk.v3.request.volume.RemoveVolumeRequest;

import java.util.Collection;
import java.util.List;


public interface IVirtualizationService {
    VApp run(VCloud vCloud, Organization organization, RunInstanceRequest runInstanceRequest);

    void start(VCloud vCloud, Organization organization, VM vm);

    void stop(VCloud vCloud, Organization organization, VM vm);

    void reboot(VCloud vCloud, Organization organization, VM vm);

    void terminate(VCloud vCloud, Organization organization, VM vm);

    void undeploy(VCloud vCloud, Organization organization, VApp vApp);

    VM describe(VCloud vCloud, Organization organization, VApp vapp, VDC vdc, String vmUrl);

    void updateTags(VCloud vCloud, Organization organization, String id, Collection<ResourceTag> newTags);

    List<ResourceTag> getVmTags(VCloud vCloud, Organization organization, VM vm);

    void deleteVmTags(VCloud vCloud, Organization organization, VM vm, Collection<String> tagKeysToDelete);

    void populateWithResources(VCloud vCloud, Organization organization);

    List<Disk> listDisks(VCloud vCloud, Organization organization, String vdcId);

    VApp describeVApp(VCloud vCloud, Organization organization, String vAppUrl);

    List<VApp> listVAppsRecords(VCloud vCloud, Organization organization);

    VDC describeVDC(VCloud vCloud, Organization organization, String vdcUrl);

    void populateNetworkResources(VCloud vCloud, VDC vdc);

    Catalog describeCatalogue(VCloud vCloud, String catalogueUrl);

    void populateCatalogueResource(VCloud vCloud, CatalogItemModel catalogItemModel);

    VAppTemplate describeVAppTemplate(VCloud vCloud, Organization organizationNullable, Catalog catalog, String realResourceUrl);

    Disk createAndAttachDisk(VCloud vCloud, Organization organization, VM vm, CreateAndAttachVolumeRequest request) throws InterruptedException;

    void attachDisk(VCloud vCloud, Organization organization, VM vm, AttachVolumeRequest request);

    void detachDisk(VCloud vCloud, Organization organization, DetachVolumeRequest request);

    boolean checkResource(VCloud vCloud, Organization organization, String xmlResourceName, String url);

    boolean isVdcEnabled(VCloud vCloud, Organization organization, String xmlResourceName, String url);

    String getOrganizationHrefByName(VCloud vCloud, String organizationName);

    List<Organization> getAvailableOrganizations(VCloud vCloud);

    List<VAppTemplate> getAvailableTemplatesForOrganization(VCloud vCloud, String organizationId);

    StorageProfile getStorageInfo(VCloud vCloud, String organizationName);

    void removeDisk(VCloud vCloud, Organization organization, RemoveVolumeRequest request);

    Disk describeDisk(VCloud vCloud, Organization organization, String url);

    void updateStatus(VCloud vCloud, Organization organization, Disk diskFromProvider);

    Disk createDisk(VCloud vCloud, Organization organization, CreateVolumeRequest request);
}
