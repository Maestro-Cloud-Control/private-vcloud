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

import io.maestro3.agent.client.IVCloudHttpClient;
import io.maestro3.agent.client.VCloudDirectorApiConstants;
import io.maestro3.agent.dao.IDiskRepository;
import io.maestro3.agent.dao.ISshKeyPairDao;
import io.maestro3.agent.dao.IVAppRepository;
import io.maestro3.agent.dao.IVAppTemplateRepository;
import io.maestro3.agent.dao.IVDCRepository;
import io.maestro3.agent.dao.IVMRepository;
import io.maestro3.agent.exception.M3PrivateAgentException;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.VmwareShape;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.ResourceTag;
import io.maestro3.agent.model.base.SshKeyPair;
import io.maestro3.agent.model.catalogue.Catalog;
import io.maestro3.agent.model.catalogue.CatalogItemModel;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.agent.model.disk.StorageProfile;
import io.maestro3.agent.model.disk.VmWareDiskStatus;
import io.maestro3.agent.model.network.NetworkMetaInfo;
import io.maestro3.agent.model.template.TemplateState;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCNetworkModel;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.agent.network.client.DnsClient;
import io.maestro3.agent.network.client.DnsClientResolver;
import io.maestro3.agent.util.FileUtils;
import io.maestro3.agent.util.IpUtils;
import io.maestro3.agent.util.ManagementUtils;
import io.maestro3.agent.util.XMLParseUtils;
import io.maestro3.sdk.internal.util.JsonUtils;
import io.maestro3.sdk.internal.util.StringUtils;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;
import io.maestro3.sdk.v3.request.instance.RunInstanceRequest;
import io.maestro3.sdk.v3.request.volume.AttachVolumeRequest;
import io.maestro3.sdk.v3.request.volume.CreateAndAttachVolumeRequest;
import io.maestro3.sdk.v3.request.volume.CreateVolumeRequest;
import io.maestro3.sdk.v3.request.volume.DetachVolumeRequest;
import io.maestro3.sdk.v3.request.volume.RemoveVolumeRequest;
import org.apache.commons.lang3.StringEscapeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import static io.maestro3.agent.client.VCloudDirectorApiConstants.LIST_CATALOG_ENDPOINT;
import static io.maestro3.agent.client.VCloudDirectorApiConstants.LIST_DISKS_ENDPOINT;
import static io.maestro3.agent.client.VCloudDirectorApiConstants.LIST_VDC_ENDPOINT;
import static io.maestro3.agent.client.VCloudDirectorApiConstants.RECONFIGURE_VM;
import static io.maestro3.agent.client.VCloudDirectorApiConstants.VAPPS_QUERY_ENDPOINT;


@Service
public class VirtualizationService implements IVirtualizationService {

    private static final Logger LOG = LoggerFactory.getLogger(VirtualizationService.class);

    public static final int RETRY_DELAY = 5000;
    public static final int MAX_RETRIES = 5;

    public static final String EOL_SYMBOL = "\n";
    public static final String EOL_VMWARE_XML_SYMBOL = "&#13;";

    private IVAppTemplateRepository vAppTemplateRepository;
    private IVAppRepository vAppRepository;
    private IVDCRepository vdcRepository;
    private IVCloudHttpClient vCloudHttpClient;
    private IVMRepository vmRepository;
    private IDiskRepository diskRepository;
    private ISshKeyPairDao keyPairDao;
    private DnsClientResolver dnsClientResolver;

    private String vAppInstantiationRequestTemplate;
    private String vAppRecomposeRequestTemplate;
    private String createDiskRequestTemplate;
    private String diskAttachOrDetachRequestTemplate;
    private String undeployVAppParams;
    private String updateTagsRequestTemplate;
    private String tagDataTemplate;
    private String addSshScript;

    public static final String TEMPLATE_NAME_PLACEHOLDER = "$TEMPLATE_NAME";
    public static final String INSTANCE_NAME_PLACEHOLDER = "$INSTANCE_NAME";
    public static final String TEMPLATE_DESCRIPTION_PLACEHOLDER = "$TEMPLATE_DESCRIPTION";
    public static final String NUMBER_OF_VIRTUAL_CPUS_PLACEHOLDER = "$NUMBER_OF_VIRTUAL_CPUS";
    public static final String NUMBER_OF_MEMORY_MB_PLACEHOLDER = "$NUMBER_OF_MEMORY_MB";
    public static final String RESERVATION_PLACEHOLDER = "$RESERVATION";
    public static final String CUSTOMIZATION_SCRIPT_PLACEHOLDER = "$CUSTOMIZATION_SCRIPT";
    public static final String WEIGHT_PLACEHOLDER = "$WEIGHT";
    public static final String VM_HREF_PLACEHOLDER = "$VM_HREF";
    public static final String SOURCE_TEMPLATE_PLACEHOLDER = "$SOURCE_TEMPLATE";
    public static final String NETWORK_NAME_PLACEHOLDER = "$NETWORK_NAME";
    public static final String NETWORK_HREF_PLACEHOLDER = "$NETWORK_HREF";
    public static final String DISK_NAME_PLACEHOLDER = "$DISK_NAME";
    public static final String DISK_HREF_PLACEHOLDER = "$DISK_HREF";
    public static final String DISK_SIZE_PLACEHOLDER = "$DISK_SIZE_IN_MB";
    public static final String DISK_DESCRIPTION_PLACEHOLDER = "$DISK_DESCRIPTION";
    private static final String FORCE_UNDEPLOY = "force";
    private static final String DEFAULT_POWER_OFF = "powerOff";
    private static final String UNDEPLOY_ACTION_PLACEHOLDER = "$UNDEPLOY_ACTION";
    private static final String TAG_DATA = "$METADATA_ENTRIES";
    private static final String TAG_KEY = "$TAG_KEY";
    private static final String SSH_KEY_PLACEHOLDER = "$SSH";
    private static final String DNS_SERVER_PLACEHOLDER = "$DNS";
    private static final String DNS_DOMAIN_PLACEHOLDER = "$DOMAIN";
    private static final String TAG_VALUE = "$TAG_VALUE";
    private static final String STORAGE_PROFILE_URL = "$STORAGE_PROFILE_URL";
    private static final String STORAGE_PROFILE_ID = "$STORAGE_PROFILE_ID";
    private static final String STORAGE_SIZE_BYTES = "$STORAGE_SIZE_BYTES";
    private static final String STORAGE_SIZE_KB = "$STORAGE_SIZE_KB";
    private static final String VM_UID_PREFIX = "urn:vcloud:vm:";
    private static final String VM_TAG_REQUEST_PREFIX = "vm-";

    // Concurrent lock map for synchronizing grouped vApp creation
    private final Map<String, Object> groupLocks = new ConcurrentHashMap<>();

    @Autowired
    public VirtualizationService(IVAppTemplateRepository vAppTemplateRepository,
                                 IVAppRepository vAppRepository, IVCloudHttpClient vCloudHttpClient,
                                 IVMRepository vmRepository, IDiskRepository diskRepository,
                                 IVDCRepository vdcRepository, ISshKeyPairDao keyPairDao,
                                 DnsClientResolver dnsClientResolver) throws IOException {
        this.vdcRepository = vdcRepository;
        this.vAppRepository = vAppRepository;
        this.vCloudHttpClient = vCloudHttpClient;
        this.keyPairDao = keyPairDao;
        this.vmRepository = vmRepository;
        this.diskRepository = diskRepository;
        this.vAppTemplateRepository = vAppTemplateRepository;
        this.dnsClientResolver = dnsClientResolver;
        vAppInstantiationRequestTemplate = FileUtils.readFile("vAppInstantiationRequest.xml");
        vAppRecomposeRequestTemplate = FileUtils.readFile("vAppRecomposeRequest.xml");
        undeployVAppParams = FileUtils.readFile("undeployVAppParams.xml");
        createDiskRequestTemplate = FileUtils.readFile("createDiskParams.xml");
        diskAttachOrDetachRequestTemplate = FileUtils.readFile("diskAttachOrDetachParams.xml");
        diskAttachOrDetachRequestTemplate = FileUtils.readFile("diskAttachOrDetachParams.xml");
        updateTagsRequestTemplate = FileUtils.readFile("updateTagsRequest.xml");
        tagDataTemplate = FileUtils.readFile("metadataEntries.xml");
        addSshScript = FileUtils.readFile("addSshScript.sh");
    }

    @Override
    public VApp run(VCloud vCloud, Organization organization, RunInstanceRequest request) {
        ManagementUtils.isManagementAvailable(vCloud, organization);
        String imageId = request.getImageId();
        String instanceName = request.getInstanceName();
        String groupIdentifier = getGroupIdentifier(request);
        VmwareShape vmwareShape = vCloud.resolveShapeByName(request.getShape());
        String defaultVdcHref = organization.getDefaultVdcHref();
        VDC vdc = vdcRepository.findByUrlAndCloudId(organization.getDefaultVdcHref(), vCloud.getId());

        String sshPublicPart = null;
        if (StringUtils.isNotBlank(request.getKeyName())) {
            SshKeyPair keyPair = keyPairDao.get(PrivateCloudType.VMWARE, request.getTenantName(),
                    request.getRegion(), request.getKeyName());
            if (keyPair == null) {
                throw new ReadableAgentException("Specified key is not found by name %s", request.getKeyName());
            }
            sshPublicPart = keyPair.getPublicPart();
        }

        int availableIpInNetwork = resolveAvailableIpCount(vCloud, vdc, organization.getDefaultNetworkHref());
        if (availableIpInNetwork <= 0) {
            throw new ReadableAgentException("Default network has not available ip. Instance can't be run");
        }
        String storagePolicyUrl = organization.getDefaultStoragePolicy();
        String[] split = storagePolicyUrl.split("/");
        String storagePolicyId = split[split.length - 1];
        checkMemoryAvailable(vCloud, storagePolicyUrl, vmwareShape.getDiskSizeMb() * 1024);
        VAppTemplate template = vAppTemplateRepository.findByOrganizationIdAndCloudIdAndAlias(organization.getId(), vCloud.getId(), imageId);
        if (template == null) {
            template = vAppTemplateRepository.findByCloudIdAndAliasAndIsPublic(vCloud.getId(), imageId, true);
            if (template == null) {
                throw new ReadableAgentException("Template is not found by alias " + imageId);
            }
        }
        if (!TemplateState.AVAILABLE.equals(template.getState())) {
            throw new ReadableAgentException("Template is not available. Try again later or contact your administrator");
        }
        String networkName = extractNetworkName(vdc, organization.getDefaultNetworkHref());
        String scriptContent = prepareScript(vCloud, organization, request, sshPublicPart);
        long storageKb = vmwareShape.getDiskSizeMb() * 1024;

        VApp vApp;

        if (StringUtils.isNotBlank(groupIdentifier)) {
            LOG.info("Processing grouped vApp creation for instance '{}' with groupIdentifier '{}', organizationId='{}', cloudId='{}'",
                    instanceName, groupIdentifier, organization.getId(), vCloud.getId());
            vApp = processGroupedVApp(vCloud, organization, request, groupIdentifier, instanceName,
                    vmwareShape, vdc, template, scriptContent, networkName, storagePolicyUrl, storagePolicyId,
                    storageKb, defaultVdcHref);
            LOG.info("Grouped vApp processing completed for instance '{}', vAppId='{}', vAppName='{}'",
                    instanceName, vApp.getId(), vApp.getName());
        } else {
            LOG.info("Processing ungrouped vApp creation for instance '{}', organizationId='{}', cloudId='{}'",
                    instanceName, organization.getId(), vCloud.getId());
            vApp = processUngroupedVApp(vCloud, organization, instanceName, template, vmwareShape, vdc,
                    networkName, scriptContent, storagePolicyUrl, storagePolicyId, storageKb, defaultVdcHref);
            LOG.info("Ungrouped vApp processing completed for instance '{}', vAppId='{}', vAppName='{}'",
                    instanceName, vApp.getId(), vApp.getName());
        }
        return vApp;
    }

    private VApp processUngroupedVApp(VCloud vCloud, Organization organization, String instanceName, VAppTemplate template, VmwareShape vmwareShape, VDC vdc, String networkName, String scriptContent, String storagePolicyUrl, String storagePolicyId, long storageKb, String defaultVdcHref) {
        LOG.debug("Starting ungrouped vApp creation: instanceName='{}', templateId='{}', shape='{}', networkName='{}'",
                instanceName, template.getId(), vmwareShape.getNameAlias(), networkName);
        VApp vApp;
        String vAppName = determineVAppName(null, instanceName);
        LOG.debug("Determined vApp name: '{}' for instance '{}'", vAppName, instanceName);
        vApp = createNewVApp(vCloud, organization, vAppName, instanceName, template,
                vmwareShape, vdc, networkName, scriptContent,
                storagePolicyUrl, storagePolicyId, storageKb, defaultVdcHref);
        LOG.debug("New vApp created with URL: '{}', saving to repository", vApp.getUrl());
        vApp = vAppRepository.save(vApp);
        LOG.debug("vApp saved with id='{}', adding to VDC resources", vApp.getId());
        vdc.getvApps().add(new VDCResourceModel(vApp.getId(), vApp.getName(), vApp.getUrl()));
        vdcRepository.save(vdc);
        LOG.info("Ungrouped vApp creation finished: vAppId='{}', vAppName='{}', instanceName='{}'",
                vApp.getId(), vApp.getName(), instanceName);
        return vApp;
    }

    private VApp processGroupedVApp(VCloud vCloud, Organization organization, RunInstanceRequest request, String groupIdentifier, String instanceName, VmwareShape vmwareShape, VDC vdc, VAppTemplate template, String scriptContent, String networkName, String storagePolicyUrl, String storagePolicyId, long storageKb, String defaultVdcHref) {
        LOG.debug("Starting grouped vApp processing: groupIdentifier='{}', instanceName='{}', templateId='{}'",
                groupIdentifier, instanceName, template.getId());
        VApp vApp;
        VApp existingVApp;
        String lockKey = buildGroupLockKey(organization.getId(), vCloud.getId(), groupIdentifier);
        LOG.debug("Acquiring lock for grouped vApp creation, lockKey='{}'", lockKey);
        Object lock = groupLocks.computeIfAbsent(lockKey, k -> new Object());

        synchronized (lock) {
            LOG.debug("Lock acquired for lockKey='{}', checking for existing vApp", lockKey);
            try {
                existingVApp = vAppRepository.findByOrganizationIdAndCloudIdAndName(
                        organization.getId(), vCloud.getId(), groupIdentifier
                );

                if (existingVApp != null) {
                    LOG.info("Found existing vApp for group '{}': vAppId='{}', vAppName='{}', vmCount={}",
                            groupIdentifier, existingVApp.getId(), existingVApp.getName(),
                            existingVApp.getVms() != null ? existingVApp.getVms().size() : 0);
                    validateExistingVms(existingVApp, instanceName, groupIdentifier);
                    LOG.debug("Validation passed, adding VM '{}' to existing vApp '{}'", instanceName, existingVApp.getName());
                    vApp = addVmToExistingVApp(vCloud, organization, existingVApp, request, vmwareShape,
                            vdc, template, scriptContent, networkName,
                            storagePolicyUrl, storagePolicyId, storageKb);
                    LOG.info("VM '{}' added to existing vApp '{}' successfully", instanceName, existingVApp.getName());
                } else {
                    LOG.info("No existing vApp found for group '{}', creating new vApp", groupIdentifier);
                    String vAppName = determineVAppName(groupIdentifier, instanceName);
                    LOG.debug("Determined vApp name: '{}' for groupIdentifier='{}'", vAppName, groupIdentifier);
                    vApp = createNewVApp(vCloud, organization, vAppName, instanceName, template,
                            vmwareShape, vdc, networkName, scriptContent,
                            storagePolicyUrl, storagePolicyId, storageKb, defaultVdcHref);
                    vApp.setGroupIdentifier(groupIdentifier);
                    LOG.debug("New grouped vApp created with URL: '{}', groupIdentifier='{}', saving to repository",
                            vApp.getUrl(), groupIdentifier);
                    vApp = vAppRepository.save(vApp);
                    vdc.getvApps().add(new VDCResourceModel(vApp.getId(), vApp.getName(), vApp.getUrl()));
                    vdcRepository.save(vdc);
                    LOG.info("New grouped vApp saved: vAppId='{}', vAppName='{}', groupIdentifier='{}'",
                            vApp.getId(), vApp.getName(), groupIdentifier);
                }
            } finally {
                LOG.debug("Releasing lock for lockKey='{}'", lockKey);
                groupLocks.remove(lockKey);
            }
        }
        return vApp;
    }

    private void validateExistingVms(VApp existingVApp, String instanceName, String groupIdentifier) {
        LOG.debug("Validating existing VMs in vApp '{}' (id={}) for duplicate instanceName='{}'",
                existingVApp.getName(), existingVApp.getId(), instanceName);
        List<VM> existingVmsInGroup = vmRepository.findByvAppId(existingVApp.getId());
        LOG.debug("Found {} existing VMs in vApp '{}'", existingVmsInGroup.size(), existingVApp.getName());
        boolean vmNameExists = existingVmsInGroup.stream()
                .anyMatch(vm -> instanceName.equals(vm.getName()));

        if (vmNameExists) {
            LOG.warn("VM name conflict: VM with name '{}' already exists in group '{}' (vAppId='{}')",
                    instanceName, groupIdentifier, existingVApp.getId());
            throw new ReadableAgentException(
                    String.format("VM with name %s already exists in group %s", instanceName, groupIdentifier)
            );
        }
        LOG.debug("Validation passed: no duplicate VM name '{}' found in group '{}'", instanceName, groupIdentifier);
    }

    private String buildGroupLockKey(String organizationId, String cloudId, String groupIdentifier) {
        return organizationId + ":" + cloudId + ":" + groupIdentifier;
    }

    private String getGroupIdentifier(RunInstanceRequest request) {
        Map<String, String> additionalData = request.getAdditionalData();
        if (CollectionUtils.isEmpty(additionalData)) {
            LOG.debug("No additionalData in request, groupIdentifier is null");
            return null;
        }
        String groupIdentifier = additionalData.get("groupIdentifier");
        LOG.debug("Extracted groupIdentifier='{}' from request additionalData", groupIdentifier);
        return groupIdentifier;
    }

    private String determineVAppName(String groupIdentifier, String instanceName) {
        String vAppName;
        if (StringUtils.isNotBlank(groupIdentifier)) {
            vAppName = groupIdentifier;
            LOG.debug("Using group-based vApp naming: groupIdentifier='{}' -> vAppName='{}'", groupIdentifier, vAppName);
        } else {
            vAppName = instanceName;
            LOG.debug("Using instance-based vApp naming: instanceName='{}' -> vAppName='{}'", instanceName, vAppName);
        }
        return vAppName;
    }

    private VApp createNewVApp(VCloud vCloud, Organization organization, String vAppName,
                               String instanceName, VAppTemplate template, VmwareShape vmwareShape,
                               VDC vdc, String networkName, String scriptContent,
                               String storagePolicyUrl, String storagePolicyId, long storageKb,
                               String defaultVdcHref) {
        LOG.debug("Creating new vApp: vAppName='{}', instanceName='{}', templateHref='{}', cpuCount={}, memoryMb={}, storageKb={}",
                vAppName, instanceName, template.getHref(), vmwareShape.getCpuCount(), vmwareShape.getMemorySizeMb(), storageKb);
        String vAppInstantiationUrl = defaultVdcHref + VCloudDirectorApiConstants.ACTION_INSTANTIATE_VAPP_TEMPLATE;
        LOG.debug("vApp instantiation URL: '{}'", vAppInstantiationUrl);

        String vAppInstantiationRequest = vAppInstantiationRequestTemplate.replace(TEMPLATE_NAME_PLACEHOLDER, vAppName)
                .replace(INSTANCE_NAME_PLACEHOLDER, instanceName)
                .replace(TEMPLATE_DESCRIPTION_PLACEHOLDER, instanceName)
                .replace(SOURCE_TEMPLATE_PLACEHOLDER, template.getHref())
                .replace(VM_HREF_PLACEHOLDER, template.getVmHref())
                .replace(NETWORK_NAME_PLACEHOLDER, networkName)
                .replace(NETWORK_HREF_PLACEHOLDER, organization.getDefaultNetworkHref())
                .replace(STORAGE_PROFILE_URL, storagePolicyUrl)
                .replace(STORAGE_PROFILE_ID, storagePolicyId)
                .replace(STORAGE_SIZE_KB, String.valueOf(storageKb))
                .replace(STORAGE_SIZE_BYTES, String.valueOf(storageKb * 1024))
                .replace(NUMBER_OF_VIRTUAL_CPUS_PLACEHOLDER, String.valueOf(vmwareShape.getCpuCount()))
                .replace(NUMBER_OF_MEMORY_MB_PLACEHOLDER, String.valueOf(vmwareShape.getMemorySizeMb()))
                .replace(WEIGHT_PLACEHOLDER, String.valueOf(vmwareShape.getMemorySizeMb() * 10))
                .replace(RESERVATION_PLACEHOLDER, String.valueOf(vmwareShape.getMemorySizeMb() / 2))
                .replace(CUSTOMIZATION_SCRIPT_PLACEHOLDER, scriptContent);

        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.VAPP_TEMPLATE_INSTANTIAT_PARAMS_CONTENT_TYPE);
        LOG.debug("Sending vApp instantiation request to vCloud Director, networkName='{}', storagePolicyId='{}'",
                networkName, storagePolicyId);
        String response = vCloudHttpClient.doPost(vAppInstantiationUrl, vCloud, headers, vAppInstantiationRequest);
        LOG.trace("vApp instantiation response received, responseLength={}", response != null ? response.length() : 0);

        VApp vApp = XMLParseUtils.parseVAppResponse(organization, response);
        vApp.setvAppTemplateId(template.getId());
        vApp.setOur(true);
        vApp.setRequestedShape(vmwareShape.getNameAlias());
        LOG.info("New vApp created successfully: vAppName='{}', vAppUrl='{}', templateId='{}', shape='{}'",
                vApp.getName(), vApp.getUrl(), template.getId(), vmwareShape.getNameAlias());
        return vApp;
    }

    private VApp addVmToExistingVApp(VCloud vCloud, Organization organization, VApp existingVApp,
                                     RunInstanceRequest request, VmwareShape vmwareShape, VDC vdc,
                                     VAppTemplate template, String scriptContent, String networkName,
                                     String storagePolicyUrl, String storagePolicyId, long storageKb) {
        LOG.debug("Adding VM to existing vApp: vAppId='{}', vAppName='{}', newVmName='{}', templateHref='{}'",
                existingVApp.getId(), existingVApp.getName(), request.getInstanceName(), template.getVmHref());
        String recomposeUrl = existingVApp.getUrl() + VCloudDirectorApiConstants.ACTION_RECOMPOSE_VAPP;
        LOG.debug("Recompose URL: '{}', cpuCount={}, memoryMb={}, storageKb={}",
                recomposeUrl, vmwareShape.getCpuCount(), vmwareShape.getMemorySizeMb(), storageKb);

        String vAppRecomposeRequest = vAppRecomposeRequestTemplate.replace(TEMPLATE_NAME_PLACEHOLDER, existingVApp.getName())
                .replace(INSTANCE_NAME_PLACEHOLDER, request.getInstanceName())
                .replace(TEMPLATE_DESCRIPTION_PLACEHOLDER, request.getInstanceName())
                .replace(VM_HREF_PLACEHOLDER, template.getVmHref())
                .replace(NETWORK_NAME_PLACEHOLDER, networkName)
                .replace(STORAGE_PROFILE_URL, storagePolicyUrl)
                .replace(STORAGE_PROFILE_ID, storagePolicyId)
                .replace(STORAGE_SIZE_KB, String.valueOf(storageKb))
                .replace(STORAGE_SIZE_BYTES, String.valueOf(storageKb * 1024))
                .replace(NUMBER_OF_VIRTUAL_CPUS_PLACEHOLDER, String.valueOf(vmwareShape.getCpuCount()))
                .replace(NUMBER_OF_MEMORY_MB_PLACEHOLDER, String.valueOf(vmwareShape.getMemorySizeMb()))
                .replace(WEIGHT_PLACEHOLDER, String.valueOf(vmwareShape.getMemorySizeMb() * 10))
                .replace(RESERVATION_PLACEHOLDER, String.valueOf(vmwareShape.getMemorySizeMb() / 2))
                .replace(CUSTOMIZATION_SCRIPT_PLACEHOLDER, scriptContent);

        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.RECOMPOSE_VAPP_CONTENT_TYPE);

        LOG.debug("Sending recompose request to vCloud Director for vApp '{}'", existingVApp.getName());
        String response = vCloudHttpClient.doPost(recomposeUrl, vCloud, headers, vAppRecomposeRequest);

        if (StringUtils.isBlank(response)) {
            LOG.error("Recompose vApp failed: empty response from vCloud Director for vApp '{}'", existingVApp.getName());
            throw new ReadableAgentException("Failed to recompose vApp: empty response from vCloud Director");
        }
        LOG.trace("Recompose response received, responseLength={}", response.length());

        LOG.info("Recompose vApp request submitted successfully for vApp: {}, waiting for VM to appear", existingVApp.getName());

        VApp vApp = waitForVmInVApp(vCloud, organization, existingVApp, request.getInstanceName());
        LOG.debug("VM '{}' appeared in vApp '{}', locating VM URL", request.getInstanceName(), vApp.getName());
        String newVmUrl = vApp.getVms().stream()
                .filter(vm -> request.getInstanceName().equals(vm.getName()))
                .findFirst()
                .orElseThrow(() -> {
                    LOG.error("Failed to find newly added VM '{}' in vApp '{}' after recompose, available VMs: {}",
                            request.getInstanceName(), existingVApp.getName(),
                            vApp.getVms().stream().map(vm -> vm.getName()).collect(Collectors.joining(", ")));
                    return new ReadableAgentException("Failed to find newly added VM with name " +
                            request.getInstanceName() + " in vApp " + existingVApp.getName());
                })
                .getUrl();
        LOG.debug("New VM URL located: '{}'", newVmUrl);
        String recomposeVAppTaskHref = XMLParseUtils.extractTaskHref(response);
        LOG.debug("Recompose task href extracted: '{}', starting async VM reconfiguration", recomposeVAppTaskHref);
        runVmReconfigurationAsync(vCloud, organization, vApp, newVmUrl, recomposeVAppTaskHref, storageKb);
        LOG.info("VM '{}' added to vApp '{}' successfully, async reconfiguration started", request.getInstanceName(), existingVApp.getName());
        return vApp;
    }

    private void runVmReconfigurationAsync(VCloud vCloud, Organization organization, VApp vApp, String newVmUrl,
                                           String recomposeVAppTaskHref, long storageKb) {
        LOG.info("Starting async VM reconfiguration: vmUrl='{}', taskHref='{}', storageKb={}",
                newVmUrl, recomposeVAppTaskHref, storageKb);
        CompletableFuture.runAsync(() -> runVmReconfiguration(vCloud, organization, vApp, newVmUrl, recomposeVAppTaskHref, storageKb))
                .exceptionally(ex -> {
                    LOG.error("Async VM reconfiguration failed for VM URL: {}", newVmUrl, ex);
                    return null;
                });
    }

    private void runVmReconfiguration(VCloud vCloud, Organization organization, VApp vApp, String newVmUrl,
                                      String recomposeVAppTaskHref, long storageKb) {
        LOG.debug("Running VM reconfiguration: vmUrl='{}', waiting for recompose task to complete", newVmUrl);
        waitForTaskStatus(vCloud, recomposeVAppTaskHref, "success");
        LOG.debug("Recompose task completed successfully for vmUrl='{}', updating system disk", newVmUrl);
        LOG.debug("Describing vApp url='{}'", vApp.getUrl());
        VM vm = describe(vCloud, organization, vApp, null, newVmUrl);
        LOG.debug("VM described: vmName='{}', vmId='{}', starting VM", vm.getName(), vm.getId());
        start(vCloud, organization, vm);
        LOG.info("VM reconfiguration completed successfully: vmUrl='{}', vmName='{}'", newVmUrl, vm.getName());
    }

    private VApp waitForVmInVApp(VCloud vCloud, Organization organization, VApp vApp, String expectedVmName) {
        LOG.debug("Starting wait for VM '{}' to appear in vApp '{}' (url='{}')",
                expectedVmName, vApp.getName(), vApp.getUrl());
        int maxRetries = 6;
        long initialDelay = 1000;
        long maxDelay = 30000;
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                long delay = Math.min(initialDelay * (long) Math.pow(2, attempt - 1), maxDelay);

                if (attempt > 1) {
                    LOG.debug("Waiting {}ms before retry attempt {} to check for VM '{}' in vApp '{}'",
                            delay, attempt, expectedVmName, vApp.getName());
                    Thread.sleep(delay);
                }

                LOG.trace("Fetching fresh vApp state from vCloud Director, attempt {}/{}", attempt, maxRetries);
                VApp freshVApp = describeVApp(vCloud, organization, vApp.getUrl());
                LOG.debug("vApp content on attempt {}: {}", attempt, JsonUtils.convertObjectToJson(freshVApp));
                if (freshVApp != null && freshVApp.getVms() != null) {
                    LOG.trace("vApp '{}' has {} VMs on attempt {}", freshVApp.getName(), freshVApp.getVms().size(), attempt);
                    boolean vmFound = freshVApp.getVms().stream()
                            .anyMatch(vm -> expectedVmName.equals(vm.getName()));

                    if (vmFound) {
                        LOG.info("VM '{}' found in vApp '{}' after {} attempt(s)", expectedVmName, vApp.getName(), attempt);
                        freshVApp.setId(vApp.getId());
                        freshVApp.setOur(vApp.isOur());
                        freshVApp.setvAppTemplateId(vApp.getvAppTemplateId());
                        freshVApp.setGroupIdentifier(vApp.getGroupIdentifier());
                        VApp savedVApp = vAppRepository.save(freshVApp);
                        LOG.debug("vApp saved with updated VMs, vAppId='{}'", savedVApp.getId());
                        return savedVApp;
                    }
                } else {
                    LOG.trace("vApp '{}' is null or has no VMs on attempt {}", vApp.getName(), attempt);
                }
                LOG.debug("VM '{}' not yet in vApp '{}', attempt {}/{}", expectedVmName, vApp.getName(), attempt, maxRetries);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LOG.warn("Interrupted while waiting for VM '{}' to appear in vApp '{}'", expectedVmName, vApp.getName(), e);
                break;
            } catch (Exception e) {
                LOG.warn("Error describing vApp '{}' during retry attempt {}/{}: {}",
                        vApp.getName(), attempt, maxRetries, e.getMessage());
                if (attempt == maxRetries) {
                    LOG.error("Failed to verify VM '{}' addition to vApp '{}' after {} attempts",
                            expectedVmName, vApp.getName(), maxRetries);
                }
            }
        }
        LOG.error("VM '{}' not found in vApp '{}' after {} retries, throwing exception",
                expectedVmName, vApp.getName(), maxRetries);
        throw new ReadableAgentException("Vm is not found in vApp after maximum retries");
    }

    private void waitForTaskStatus(VCloud vCloud, String taskHref, String expectedStatus) {
        LOG.debug("Starting wait for task status: taskHref='{}', expectedStatus='{}'", taskHref, expectedStatus);
        int maxRetries = 6;
        long initialDelay = 1000;
        long maxDelay = 30000;
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                long delay = Math.min(initialDelay * (long) Math.pow(2, attempt - 1), maxDelay);
                if (attempt > 1) {
                    LOG.debug("Waiting {}ms before retry attempt {} to check task status for '{}'",
                            delay, attempt, taskHref);
                    Thread.sleep(delay);
                }

                LOG.trace("Fetching task status from taskHref='{}', attempt {}/{}", taskHref, attempt, maxRetries);
                String response = vCloudHttpClient.doGet(taskHref, vCloud, headers);
                if (StringUtils.isBlank(response)) {
                    LOG.error("Failed to fetch task status: empty response from taskHref='{}'", taskHref);
                    throw new M3PrivateAgentException("Failed to fetch task status from " + taskHref);
                }

                String status = XMLParseUtils.extractTaskStatus(response);
                LOG.debug("Task status on attempt {}/{}: status='{}', expected='{}'",
                        attempt, maxRetries, status, expectedStatus);
                if (expectedStatus.equalsIgnoreCase(status)) {
                    LOG.info("Task completed with expected status '{}': taskHref='{}'", expectedStatus, taskHref);
                    return;
                } else if ("error".equalsIgnoreCase(status)) {
                    LOG.error("Task failed with error status: taskHref='{}', response='{}'",
                            taskHref, response.substring(0, Math.min(response.length(), 500)));
                    throw new M3PrivateAgentException("Vm configuration task failed");
                }
                LOG.trace("Task status '{}' does not match expected '{}', continuing polling", status, expectedStatus);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LOG.warn("Interrupted while waiting for task status '{}' on taskHref='{}'", expectedStatus, taskHref, e);
                break;
            } catch (M3PrivateAgentException e) {
                throw e;
            } catch (Exception e) {
                LOG.warn("Error checking task status on attempt {}/{} for taskHref='{}': {}",
                        attempt, maxRetries, taskHref, e.getMessage());
                if (attempt == maxRetries) {
                    LOG.error("Failed to get task status after {} attempts for taskHref='{}'", maxRetries, taskHref);
                }
            }
        }
        LOG.error("Task did not reach expected status '{}' after {} retries: taskHref='{}'",
                expectedStatus, maxRetries, taskHref);
        throw new ReadableAgentException("Vm is not found in vApp after maximum retries");
    }

    @Override
    public void start(VCloud vCloud, Organization organization, VM vm) {
        doInstanceAction(vCloud, organization, vm, VCloudDirectorApiConstants.ACTION_POWER_ON, SdkInstanceState.STARTING);
    }

    @Override
    public void stop(VCloud vCloud, Organization organization, VM vm) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.UNDEPLOY_PARAMS_CONTENT_TYPE);
        String requestBody = undeployVAppParams.replace(UNDEPLOY_ACTION_PLACEHOLDER,
                vCloud.isForceUndeploy() ? FORCE_UNDEPLOY : DEFAULT_POWER_OFF);
        doInstanceAction(vCloud, organization, vm, VCloudDirectorApiConstants.ACTION_UNDEPLOY, SdkInstanceState.STOPPING, headers, requestBody);
    }

    @Override
    public void reboot(VCloud vCloud, Organization organization, VM vm) {
        doInstanceAction(vCloud, organization, vm, VCloudDirectorApiConstants.ACTION_REBOOT, SdkInstanceState.REBOOTING);
    }

    private void doInstanceAction(VCloud vCloud, Organization organization, VM vm, String endpoint, SdkInstanceState instanceState) {
        doInstanceAction(vCloud, organization, vm, endpoint, instanceState, new HashMap<>(), "");
    }

    private void doInstanceAction(VCloud vCloud, Organization organization, VM vm, String endpoint, SdkInstanceState instanceState, Map<String, String> headers, String body) {
        ManagementUtils.isManagementAvailable(vCloud, organization);
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doPost(vm.getUrl() + endpoint, vCloud, headers, body);
        if (StringUtils.isBlank(response)) {
            throw new ReadableAgentException("Can't execute requested action");
        }
        vm.setStatus(instanceState);
        vm.setUpdatedDate(new Date());
        vm.setWaitingOperationEnd(true);
        vmRepository.save(vm);
    }

    @Override
    public void terminate(VCloud vCloud, Organization organization, VM vm) {
        ManagementUtils.isManagementAvailable(vCloud, organization);
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
            vCloudHttpClient.doDelete(vm.getUrl() + VCloudDirectorApiConstants.FORCE_TRUE_PARAMETER, vCloud, headers);
            vm.setStatus(SdkInstanceState.SHUTTING_DOWN);
            vm.setUpdatedDate(new Date());
            vm.setWaitingOperationEnd(true);
            vmRepository.updateStatus(vm.getVmId(), SdkInstanceState.SHUTTING_DOWN, new Date(), true);
        } catch (Exception e) {
            LOG.error("Failed to terminate instance: {}", e.getMessage(), e);
            throw new M3PrivateAgentException("Failed to terminate instance: " + e.getMessage());
        }
    }

    @Override
    public void undeploy(VCloud vCloud, Organization organization, VApp vApp) {
        ManagementUtils.isManagementAvailable(vCloud, organization);
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
            vCloudHttpClient.doDelete(vApp.getUrl() + VCloudDirectorApiConstants.FORCE_TRUE_PARAMETER, vCloud, headers);
            vAppRepository.delete(vApp);
        } catch (Exception e) {
            LOG.error("Failed to delete vApp: {}", e.getMessage(), e);
            throw new M3PrivateAgentException("Failed to delete vApp: " + e.getMessage());
        }
    }

    @Override
    public VM describe(VCloud vCloud, Organization organization, VApp vapp, VDC vdc, String vmUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response;
        try {
            response = vCloudHttpClient.doGet(vmUrl, vCloud, headers);
        } catch (ReadableAgentException ex) {
            return null;
        }
        if (Objects.isNull(response)) {
            return null;
        }
        VM vm = XMLParseUtils.parseVMResponse(organization, response);
        if (vapp != null) {
            vm.setvAppId(vapp.getId());
            vm.setOur(vapp.isOur());
        }
        if (vdc != null) {
            vm.setVdc(vdc.getName());
            Map<String, String> profiles = vdc.getStorageProfiles().stream()
                    .collect(Collectors.toMap(VDCResourceModel::getUrl, VDCResourceModel::getName));
            vm.getAttachedDisks()
                    .forEach(disk -> disk.setStorageProfileName(profiles.get(disk.getStorageProfileHref())));
        }
        vm.setTags(getVmTags(vCloud, organization, vm));
        return vm;
    }

    @Override
    public void populateWithResources(VCloud vCloud, Organization organization) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.VCLOUD_AUTH_CONTEXT_HEADER, organization.getOrganizationName());
        headers.put(VCloudDirectorApiConstants.VCLOUD_TENANT_CONTEXT_HEADER, organization.getOrganizationId());

        String vdcResponse = vCloudHttpClient.doGet(vCloud.getServer() + LIST_VDC_ENDPOINT, vCloud, headers);
        String catalogResponse = vCloudHttpClient.doGet(vCloud.getServer() + LIST_CATALOG_ENDPOINT, vCloud, headers);
        if (Objects.isNull(vdcResponse) || Objects.isNull(catalogResponse)) {
            return;
        }
        XMLParseUtils.populate(vdcResponse, catalogResponse, organization);
    }

    @Override
    public List<Disk> listDisks(VCloud vCloud, Organization organization, String vdcId) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.VCLOUD_AUTH_CONTEXT_HEADER, organization.getOrganizationName());
        headers.put(VCloudDirectorApiConstants.VCLOUD_TENANT_CONTEXT_HEADER, organization.getOrganizationId());

        String disks = vCloudHttpClient.doGet(vCloud.getServer() + String.format(LIST_DISKS_ENDPOINT, vdcId), vCloud, headers);
        return XMLParseUtils.parseDisks(vCloud, organization, disks);
    }

    @Override
    public VApp describeVApp(VCloud vCloud, Organization organization, String vAppUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vAppUrl, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        VApp vApp = XMLParseUtils.parseVAppResponse(organization, response);
        return vApp;
    }

    @Override
    public List<VApp> listVAppsRecords(VCloud vCloud, Organization organization) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vCloud.getServer() + VAPPS_QUERY_ENDPOINT, vCloud, headers);
        if (Objects.isNull(response)) {
            return Collections.emptyList();
        }
        return XMLParseUtils.parseVAppRecordQuery(response);
    }

    @Override
    public VDC describeVDC(VCloud vCloud, Organization organization, String vdcUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vdcUrl, vCloud, headers);
        VDC vdc = XMLParseUtils.parseVDC(organization, response);
        if (Objects.isNull(vdc)) {
            return null;
        }
        populateNetworkResources(vCloud, vdc);
        return vdc;
    }

    @Override
    public void populateNetworkResources(VCloud vCloud, VDC vdc) {
        List<VDCNetworkModel> networks = vdc.getNetworks();
        if (CollectionUtils.isEmpty(networks)) {
            return;
        }
        for (VDCNetworkModel network : networks) {
            NetworkMetaInfo networkMetaInfo = describeNetworkMeta(vCloud, network.getUrl());
            if (networkMetaInfo.getParentNetwork() != null) {
                network.setParentUrl(networkMetaInfo.getParentNetwork().getUrl());
            }
        }
    }

    private NetworkMetaInfo describeNetworkMeta(VCloud vCloud, String networkUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(networkUrl, vCloud, headers);
        NetworkMetaInfo networkMetaInfo = XMLParseUtils.parseNetwork(response);
        NetworkMetaInfo parentNetwork = networkMetaInfo.getParentNetwork();
        if (parentNetwork != null) {
            networkMetaInfo.setParentNetwork(describeNetworkMeta(vCloud, parentNetwork.getUrl()));
        }
        networkMetaInfo.setUrl(networkUrl);
        return networkMetaInfo;
    }

    @Override
    public Catalog describeCatalogue(VCloud vCloud, String catalogueUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(catalogueUrl, vCloud, headers);
        Catalog catalog = XMLParseUtils.parseCatalogue(response);
        if (Objects.isNull(catalog)) {
            return null;
        }
        return catalog;
    }

    @Override
    public void populateCatalogueResource(VCloud vCloud, CatalogItemModel catalogItemModel) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(catalogItemModel.getUrl(), vCloud, headers);
        if (Objects.isNull(response)) {
            return;
        }
        XMLParseUtils.populateCatalogueResource(response, catalogItemModel);
    }

    @Override
    public VAppTemplate describeVAppTemplate(VCloud vCloud, Organization organizationNullable, Catalog catalog, String vAppTemplateUrl) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vAppTemplateUrl, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        VAppTemplate vAppTemplate = XMLParseUtils.parseVAppTemplateResponse(vCloud, organizationNullable, catalog, response);
        return vAppTemplate;
    }

    @Override
    public Disk createAndAttachDisk(VCloud vCloud, Organization organization, VM vm, CreateAndAttachVolumeRequest request) throws InterruptedException {
        ManagementUtils.isManagementAvailable(vCloud, organization);

        String defaultVdcHref = organization.getDefaultVdcHref();
        String createDiskUrl = defaultVdcHref + VCloudDirectorApiConstants.CREATE_DISK;

        checkMemoryAvailable(vCloud, organization.getDefaultStoragePolicy(), request.getSizeInGB() * 1024L);

        String createDisk = createDiskRequestTemplate.replace(DISK_NAME_PLACEHOLDER, request.getVolumeName())
                .replace(DISK_DESCRIPTION_PLACEHOLDER, request.getVolumeName())
                .replace(DISK_SIZE_PLACEHOLDER, String.valueOf(request.getSizeInGB() * VCloudDirectorApiConstants.MB_IN_GB));

        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.CREATE_DISC_PARAMS_CONTENT_TYPE);
        String response = vCloudHttpClient.doPost(createDiskUrl, vCloud, headers, createDisk);

        if (response == null) {
            throw new M3PrivateAgentException("Failed to create disk with name: " + request.getVolumeName());
        }

        Disk disk = XMLParseUtils.parseDisk(organization, response);
        disk.setMaestroId(request.getVolumeId());
        diskRepository.save(disk);

        //TODO 4/14/2020 should be reworked with async tasks after supporting async tasks on m3-sdk
        int retryCounter = 0;
        while (VmWareDiskStatus.READY != disk.getStatus() && retryCounter < MAX_RETRIES) {
            Thread.sleep(RETRY_DELAY);
            response = vCloudHttpClient.doGet(disk.getUrl(), vCloud, headers);
            Disk updatedDisk = XMLParseUtils.parseDisk(organization, response);
            disk.setStatus(updatedDisk.getStatus());
            retryCounter += 1;
        }
        diskRepository.save(disk);
        if (retryCounter == MAX_RETRIES) {
            LOG.error("Disk was created but not attached, because it didn`t changed it state in provided time: {}", disk.getVmId());
            return disk;
        }

        attachOrDetachDisk(vCloud, disk, vm, VCloudDirectorApiConstants.ATTACH_DISK);
        disk.setVmWareVMId(vm.getVmId());
        diskRepository.save(disk);
        return disk;
    }

    @Override
    public void attachDisk(VCloud vCloud, Organization organization, VM vm, AttachVolumeRequest request) {
        ManagementUtils.isManagementAvailable(vCloud, organization);
        Disk disk = diskRepository.findByVmId(request.getVolumeId());
        if (disk.isAttached()) {
            throw new ReadableAgentException("Disk " + disk.getVmId() + " is already attached");
        }
        attachOrDetachDisk(vCloud, disk, vm, VCloudDirectorApiConstants.ATTACH_DISK);
        disk.setVmWareVMId(vm.getVmId());
        diskRepository.save(disk);
    }

    @Override
    public void detachDisk(VCloud vCloud, Organization organization, DetachVolumeRequest request) {
        ManagementUtils.isManagementAvailable(vCloud, organization);
        Disk disk = diskRepository.findByVmId(request.getVolumeId());
        VM vm = vmRepository.findByVmId(request.getInstanceId());
        if (disk != null) {
            attachOrDetachDisk(vCloud, disk, vm, VCloudDirectorApiConstants.DETACH_DISK);
            disk.setVmWareVMId(null);
            diskRepository.save(disk);
        } else {
            DiskModel diskModel = vm.getAttachedDisks().stream()
                    .filter(dm -> dm.getDiskAttachId().equals(request.getVolumeId()))
                    .findFirst().orElse(null);
            if (diskModel == null) {
                throw new M3PrivateAgentException("Can't find requested disk");
            }
            Map<String, String> headers = new HashMap<>();
            headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
            String vmDataXml = vCloudHttpClient.doGet(vm.getUrl(), vCloud, headers);
            vmDataXml = XMLParseUtils.excludeDetachedDisk(vmDataXml, request.getVolumeId());
            headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.RECONFIGURE_VM_METADATA_TYPE);
            vCloudHttpClient.doPost(vm.getUrl() + RECONFIGURE_VM, vCloud, headers, vmDataXml);
        }
    }

    @Override
    public boolean checkResource(VCloud vCloud, Organization organization, String xmlResourceName, String url) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(url, vCloud, headers);
        if (StringUtils.isBlank(response)) {
            return false;
        }
        return XMLParseUtils.isAvailable(response, xmlResourceName);
    }

    @Override
    public boolean isVdcEnabled(VCloud vCloud, Organization organization, String xmlResourceName, String url) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(url, vCloud, headers);
        if (StringUtils.isBlank(response)) {
            return false;
        }
        VDC vdc = XMLParseUtils.parseVDC(organization, response);
        return XMLParseUtils.isAvailable(response, xmlResourceName) && vdc != null && vdc.isEnabled();
    }

    @Override
    public String getOrganizationHrefByName(VCloud vCloud, String organizationName) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vCloud.getServer() + VCloudDirectorApiConstants.API_ORGANIZATIONS_ENDPOINT, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        return XMLParseUtils.getOrganizationHref(organizationName, response);
    }

    @Override
    public List<Organization> getAvailableOrganizations(VCloud vCloud) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vCloud.getServer() + VCloudDirectorApiConstants.API_ORGANIZATIONS_ENDPOINT, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        return XMLParseUtils.getOrganizations(response);
    }

    @Override
    public List<VAppTemplate> getAvailableTemplatesForOrganization(VCloud vCloud, String organizationId) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(vCloud.getServer() + VCloudDirectorApiConstants.LIST_TEMPLATES_ENDPOINT, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        return XMLParseUtils.parseTemplates(response).stream()
                .filter(vAppTemplate -> vAppTemplate.isPublic() || vAppTemplate.getOrganizationId().equals(organizationId))
                .collect(Collectors.toList());
    }

    @Override
    public StorageProfile getStorageInfo(VCloud vCloud, String url) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(url, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        return XMLParseUtils.parseStorageProfile(response);
    }

    @Override
    public void removeDisk(VCloud vCloud, Organization organization, RemoveVolumeRequest request) {
        Disk disk = diskRepository.findByVmId(request.getVolumeId());
        if (disk.isAttached()) {
            throw new ReadableAgentException("Disk " + disk.getVmId() + " is attached and can not be removed");
        }
        ManagementUtils.isManagementAvailable(vCloud, organization);
        try {

            Map<String, String> headers = new HashMap<>();
            headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
            vCloudHttpClient.doDelete(disk.getUrl() + VCloudDirectorApiConstants.FORCE_TRUE_PARAMETER, vCloud, headers);
        } catch (Exception e) {
            LOG.error("Failed to remove disk: {}", e.getMessage(), e);
            throw new M3PrivateAgentException("Failed to remove disk: " + e.getMessage());
        }
    }

    // TODO: 4/21/2020 Think about replacing describe methods with different return type with function references for XMLUtils
    @Override
    public Disk describeDisk(VCloud vCloud, Organization organization, String url) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(url, vCloud, headers);
        if (Objects.isNull(response)) {
            return null;
        }
        return XMLParseUtils.parseDisk(organization, response);
    }

    @Override
    public void updateStatus(VCloud vCloud, Organization organization, Disk diskFromProvider) {
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        String response = vCloudHttpClient.doGet(diskFromProvider.getUrl() + VCloudDirectorApiConstants.ATTACHED_VMS, vCloud, headers);
        if (Objects.isNull(response)) {
            return;
        }
        XMLParseUtils.updateDiskStatus(response, diskFromProvider);
    }

    @Override
    public Disk createDisk(VCloud vCloud, Organization organization, CreateVolumeRequest request) {
        ManagementUtils.isManagementAvailable(vCloud, organization);

        String defaultVdcHref = organization.getDefaultVdcHref();
        String createDiskUrl = defaultVdcHref + VCloudDirectorApiConstants.CREATE_DISK;

        String createDisk = createDiskRequestTemplate.replace(DISK_NAME_PLACEHOLDER, request.getVolumeName())
                .replace(DISK_DESCRIPTION_PLACEHOLDER, request.getVolumeName())
                .replace(DISK_SIZE_PLACEHOLDER, String.valueOf(request.getSizeInGB() * VCloudDirectorApiConstants.MB_IN_GB));

        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.CREATE_DISC_PARAMS_CONTENT_TYPE);
        String response = vCloudHttpClient.doPost(createDiskUrl, vCloud, headers, createDisk);

        if (response == null) {
            throw new M3PrivateAgentException("Failed to create disk with name: " + request.getVolumeName());
        }

        Disk disk = XMLParseUtils.parseDisk(organization, response);
        diskRepository.save(disk);
        return disk;
    }

    @Override
    public void updateTags(VCloud vCloud, Organization organization, String id, Collection<ResourceTag> newTags) {
        ManagementUtils.isManagementAvailable(vCloud, organization);

        String preparedTagData = newTags.stream()
                .map(tag -> tagDataTemplate.replace(TAG_KEY, tag.getKey()).replace(TAG_VALUE, tag.getValue()))
                .collect(Collectors.joining("\n"));
        String request = updateTagsRequestTemplate.replace(TAG_DATA, preparedTagData);

        String vmId = id.replace(VM_UID_PREFIX, VM_TAG_REQUEST_PREFIX);
        String requestUrl = vCloud.getServer() + String.format(VCloudDirectorApiConstants.METADATA_TAGS, vmId);
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.TAGS_METADATA_TYPE);

        String response = vCloudHttpClient.doPost(requestUrl, vCloud, headers, request);
        if (StringUtils.isBlank(response)) {
            throw new ReadableAgentException("Failed to update tags for instance " + id);
        }
    }

    @Override
    public List<ResourceTag> getVmTags(VCloud vCloud, Organization organization, VM vm) {
        String vmId = vm.getVmId().replace(VM_UID_PREFIX, VM_TAG_REQUEST_PREFIX);
        String requestUrl = vCloud.getServer() + String.format(VCloudDirectorApiConstants.METADATA_TAGS, vmId);
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.TAGS_METADATA_TYPE);

        String response = vCloudHttpClient.doGet(requestUrl, vCloud, headers);
        if (StringUtils.isBlank(response)) {
            throw new ReadableAgentException("Failed to get tags for instance " + vm.getVmId());
        }
        return XMLParseUtils.parseTags(response);
    }

    @Override
    public void deleteVmTags(VCloud vCloud, Organization organization, VM vm, Collection<String> tagKeysToDelete) {
        String vmId = vm.getVmId().replace(VM_UID_PREFIX, VM_TAG_REQUEST_PREFIX);
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.DELETE_TAGS_METADATA_TYPE);
        for (String tagKey : tagKeysToDelete) {
            String requestUrl = vCloud.getServer() + String.format(VCloudDirectorApiConstants.DELETE_METADATA_TAGS, vmId, tagKey);
            try {
                vCloudHttpClient.doDelete(requestUrl, vCloud, headers);
            } catch (Exception ex) {
                throw new ReadableAgentException("Failed to get tags for instance " + vm.getVmId(), ex);
            }
        }
    }

    private String extractNetworkName(VDC vdc, String defaultNetworkHref) {
        return vdc.getNetworks().stream()
                .filter(network -> network.getUrl().equals(defaultNetworkHref))
                .findFirst()
                .orElseThrow(() -> new ReadableAgentException("Failed to get network name in organization by url %s", defaultNetworkHref))
                .getName();
    }

    private String prepareScript(VCloud vCloud, Organization organization, RunInstanceRequest request, String sshPublicPart) {
        String initScript = StringUtils.isBlank(request.getInitScript()) || !vCloud.isInitScriptAvailable()
                ? ""
                : request.getInitScript();
        String tenantDnsZone = organization.getTenantDnsZone();
        String baseUrl = "";
        if (StringUtils.isNotBlank(tenantDnsZone)) {
            LOG.info("Preparing init script for organization {} with tenant DNS zone {}", organization.getOrganizationId(), tenantDnsZone);
            DnsClient dnsClient = dnsClientResolver.resolveByZone(tenantDnsZone);
            baseUrl = dnsClient.getBaseUrl();
            LOG.info("Resolved DNS client base URL {} for tenant DNS zone {}", baseUrl, tenantDnsZone);
        } else {
            LOG.info("Preparing init script for organization {} without tenant DNS zone configured", organization.getOrganizationId());
        }

        String sshInit = StringUtils.isBlank(sshPublicPart) ? "" :
                addSshScript.replace(SSH_KEY_PLACEHOLDER, sshPublicPart)
                        .replace(DNS_SERVER_PLACEHOLDER, extractServer(baseUrl))
                        .replace(DNS_DOMAIN_PLACEHOLDER,
                                StringUtils.isNotBlank(tenantDnsZone)
                                        ? tenantDnsZone.endsWith(".")
                                        ? tenantDnsZone.substring(0, tenantDnsZone.length() - 1)
                                        : tenantDnsZone
                                        : "");
        if (StringUtils.isNotBlank(sshInit)) {
            LOG.info("Adding SSH initialization script for instance {} in organization {}. DNS server: '{}', DNS domain: '{}'",
                    request.getInstanceName(), organization.getOrganizationId(), extractServer(baseUrl),
                    StringUtils.isNotBlank(tenantDnsZone)
                            ? tenantDnsZone.endsWith(".")
                            ? tenantDnsZone.substring(0, tenantDnsZone.length() - 1)
                            : tenantDnsZone
                            : "");
        } else {
            LOG.info("No SSH initialization script will be added for instance {} in organization {}", request.getInstanceName(), organization.getOrganizationId());
        }
        initScript = initScript + "\n" + sshInit;
        return StringEscapeUtils.escapeXml10(initScript);
    }

    private String extractServer(String baseUrl) {
        if (StringUtils.isBlank(baseUrl)) {
            return "";
        }
        String urlWithoutProtocol = baseUrl.contains("://") ? baseUrl.split("://")[1] : baseUrl;
        return urlWithoutProtocol.contains(":") ? urlWithoutProtocol.split(":")[0] : urlWithoutProtocol.split("/")[0];
    }

    private void attachOrDetachDisk(VCloud vCloud, Disk disk, VM vm, String action) {
        String attachDisk = diskAttachOrDetachRequestTemplate.replace(DISK_HREF_PLACEHOLDER, disk.getUrl());
        String attachDiskUrl = vm.getUrl().concat(action);
        Map<String, String> headers = new HashMap<>();
        headers.put(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());
        headers.put(VCloudDirectorApiConstants.CONTENT_TYPE_HEADER, VCloudDirectorApiConstants.DETACH_OR_ATTACH_DISK_PARAMS_CONTENT_TYPE);

        String response = executeWithRetry(attachDiskUrl, vCloud, headers, attachDisk, disk, vm);

        if (response == null) {
            throw new M3PrivateAgentException("Failed to attach disk: " + disk.getVmId() + " to vm: " + vm.getVmId());
        }
    }

    private String executeWithRetry(String url, VCloud vCloud, Map<String, String> headers, String body, Disk disk, VM vm) {
        int retryCounter = 0;
        long delay = RETRY_DELAY;
        Exception lastException = null;

        while (retryCounter < MAX_RETRIES) {
            try {
                return vCloudHttpClient.doPost(url, vCloud, headers, body);
            } catch (Exception ex) {
                lastException = ex;
                retryCounter++;

                if (retryCounter < MAX_RETRIES) {
                    LOG.warn("Failed to execute request for disk: {} and vm: {}. Retry attempt {}/{}. Error: {}",
                            disk.getVmId(), vm.getVmId(), retryCounter, MAX_RETRIES, ex.getMessage());
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new M3PrivateAgentException("Retry interrupted for disk: " + disk.getVmId() + " to vm: " + vm.getVmId(), ie);
                    }
                    // Exponential backoff: double the delay for next retry
                    delay *= 2;
                } else {
                    LOG.error("Failed to execute request after {} retries for disk: {} and vm: {}. Error: {}",
                            MAX_RETRIES, disk.getVmId(), vm.getVmId(), ex.getMessage(), ex);
                }
            }
        }

        throw new M3PrivateAgentException("Failed to attach/detach disk: " + disk.getVmId() + " to vm: " + vm.getVmId() +
                " after " + MAX_RETRIES + " retries", lastException);
    }

    private boolean checkMemoryAvailable(VCloud vCloud, String storageUrl, long memoryInMb) {
        StorageProfile storageInfo = getStorageInfo(vCloud, storageUrl);
        if (storageInfo == null) {
            throw new ReadableAgentException("Default storage profile is not exist or not marked as 'Default'");
        }
        if (!(storageInfo.getSizeInMb() - storageInfo.getUsedMb() > memoryInMb)) {
            throw new ReadableAgentException("Storage limit exceeded");
        }
        return storageInfo.getSizeInMb() - storageInfo.getUsedMb() > memoryInMb;
    }

    private int resolveAvailableIpCount(VCloud vCloud, VDC vdc, String defaultNetworkHref) {
        NetworkMetaInfo networkMetaInfo = null;
        for (VDCNetworkModel network : vdc.getNetworks()) {
            if (network.getUrl().equals(defaultNetworkHref)) {
                String networkUrl = StringUtils.isBlank(network.getParentUrl()) ? defaultNetworkHref : network.getParentUrl();
                networkMetaInfo = describeNetworkMeta(vCloud, networkUrl);
            }
        }
        if (networkMetaInfo == null) {
            throw new ReadableAgentException("Network can't be found in target VDC");
        }
        int maxCount = IpUtils.calculateIpCountInRanges(networkMetaInfo.getIpRanges());
        return maxCount - networkMetaInfo.getIpInUseCount();
    }
}
