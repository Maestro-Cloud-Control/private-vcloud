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

package io.maestro3.agent.scheduler;

import io.maestro3.agent.dao.IVAppTemplateRepository;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.dao.IVmwareRegionRepository;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.TenantState;
import io.maestro3.agent.model.catalogue.Catalog;
import io.maestro3.agent.model.catalogue.CatalogItemModel;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.template.TemplateState;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.OrganizationResourceModel;
import io.maestro3.agent.service.IVirtualizationService;
import io.maestro3.sdk.internal.util.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class VAppTemplatesDescriber extends AbstractScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(VAppTemplatesDescriber.class);

    private IVmwareRegionRepository vCloudRepository;
    private IVmWareTenantRepository organizationRepository;
    private IVirtualizationService virtualizationService;
    private IVAppTemplateRepository vAppTemplateRepository;

    @Autowired
    public VAppTemplatesDescriber(IVmwareRegionRepository vCloudRepository, IVmWareTenantRepository organizationRepository,
                                  IVirtualizationService virtualizationService, IVAppTemplateRepository vAppTemplateRepository) {
        super(PrivateCloudType.VMWARE, true);
        this.vCloudRepository = vCloudRepository;
        this.organizationRepository = organizationRepository;
        this.virtualizationService = virtualizationService;
        this.vAppTemplateRepository = vAppTemplateRepository;
    }

    @Override
    public String getScheduleTitle() {
        return "Updating VApp templates";
    }

    @Override
    @Scheduled(cron = "${cron.update.vapp.template}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public synchronized void execute() {
        start("Beginning to update VApp templates");
        Map<String, VCloud> clouds = vCloudRepository.findAllRegionsForCloud().stream().collect(Collectors.toMap(VCloud::getId, Function.identity()));
        List<Organization> organizations = organizationRepository.findAllInCloud().stream()
            .filter(organization -> {
                if (organization.isSkipHealthCheck() || organization.getTenantState().equals(TenantState.AVAILABLE)) {
                    return true;
                }
                LOG.debug("Organization {} skipped because it state is not AVAILABLE", organization.getOrganizationId());
                return false;
            })
            .collect(Collectors.toList());

        Map<String, Set<Organization>> cataloguesMappedOnOrganization = mapOnOrganization(organizations);
        Map<String, Map<String, VAppTemplate>> existingTemplates = getAllTemplatesFromDb();
        Map<String, List<VAppTemplate>> catalogResourcesMap = new HashMap<>();
        for (Organization organization : organizations) {
            for (OrganizationResourceModel catalogue : organization.getCatalogs()) {
                VCloud vCloud = clouds.get(organization.getRegionId());
                List<VAppTemplate> templates = catalogResourcesMap.computeIfAbsent(catalogue.getUrl(),
                    k -> getTemplatesFromCatalog(vCloud, catalogue, cataloguesMappedOnOrganization));
                processTemplates(templates, existingTemplates, organization.getRegionId());
            }
        }
        for (Map<String, VAppTemplate> templates : existingTemplates.values()) {
            for (VAppTemplate value : templates.values()) {
                if (StringUtils.isBlank(value.getAlias())) {
                    vAppTemplateRepository.delete(value);
                } else {
                    value.setState(TemplateState.UNAVAILABLE);
                    vAppTemplateRepository.save(value);
                }
            }
        }
        end("VApp templates were updated");
    }

    private List<VAppTemplate> getTemplatesFromCatalog(VCloud vCloud, OrganizationResourceModel catalogue,
                                                           Map<String, Set<Organization>> cataloguesMappedOnOrganization){
        Catalog catalog = virtualizationService.describeCatalogue(vCloud, catalogue.getUrl());
        populateCatalogResources(vCloud, catalog);
        List<CatalogItemModel> vAppTemplates = catalog.getCatalogueResources().stream()
            .filter(CatalogItemModel::isTemplate)
            .collect(Collectors.toList());
        List<VAppTemplate> templates = new ArrayList<>();
        for (CatalogItemModel vAppTemplate : vAppTemplates) {
            try {
                VAppTemplate template = virtualizationService.describeVAppTemplate(vCloud,
                    catalog.isPublic()
                        ? null
                        //if catalog is not public -> collection of organizations for this catalog has only one
                        : cataloguesMappedOnOrganization.get(catalogue.getUrl()).stream().findFirst().orElseThrow(),
                    catalog, vAppTemplate.getRealResourceUrl());
                if (template != null) {
                    templates.add(template);
                }
            }catch (Exception ex){
                LOGGER.error("Failed to receive  template {} reason: {}", vAppTemplate.getId(), ex.getMessage(), ex);
            }
        }
        return templates;
    }

    private Map<String, Map<String, VAppTemplate>> getAllTemplatesFromDb() {
        List<VAppTemplate> templates = vAppTemplateRepository.findAll();
        Map<String, Map<String, VAppTemplate>> result = new HashMap<>();
        for (VAppTemplate template : templates) {
            Map<String, VAppTemplate> newMap = result.computeIfAbsent(template.getCloudId(), k -> new HashMap<>());
            newMap.put(template.getVmwareId(), template);
        }
        return result;
    }

    private void populateCatalogResources(VCloud vCloud, Catalog describedCatalog) {
        for (int i = 0; i < describedCatalog.getCatalogueResources().size(); i++) {
            CatalogItemModel catalogItemModel = describedCatalog.getCatalogueResources().get(i);
            virtualizationService.populateCatalogueResource(vCloud, catalogItemModel);
        }
    }

    private void processTemplates(List<VAppTemplate> vAppTemplates, Map<String, Map<String, VAppTemplate>> existingTemplates, String cloudId) {
        for (VAppTemplate template : vAppTemplates) {
            template.setCloudId(cloudId);
            template.setId(null);
            try {
                Map<String, VAppTemplate> templatesRelatedToVCloud = existingTemplates
                    .computeIfAbsent(template.getCloudId(), k -> new HashMap<>());
                VAppTemplate existingTemplate = templatesRelatedToVCloud.get(template.getVmwareId());
                if (existingTemplate != null) {
                    template.setId(existingTemplate.getId());
                    templatesRelatedToVCloud.remove(template.getVmwareId());
                    template.setAlias(existingTemplate.getAlias());
                    vAppTemplateRepository.save(template);
                    continue;
                }
                vAppTemplateRepository.save(template);
            } catch (Exception ex) {
                LOGGER.error("Failed to update  template {} reason: {}", template.getId(), ex.getMessage());
            }
        }
    }

    private Map<String, Set<Organization>> mapOnOrganization(List<Organization> organizations) {
        Map<String, Set<Organization>> cataloguesMappedOnOrganization = new HashMap<>();
        for (Organization organization : organizations) {
            for (OrganizationResourceModel catalogue : organization.getCatalogs()) {
                if (cataloguesMappedOnOrganization.containsKey(catalogue.getUrl())) {
                    cataloguesMappedOnOrganization.get(catalogue.getUrl()).add(organization);
                    continue;
                }
                Set<Organization> cataloguesOrganizations = new HashSet<>();
                cataloguesOrganizations.add(organization);
                cataloguesMappedOnOrganization.put(catalogue.getUrl(), cataloguesOrganizations);
            }
        }
        return cataloguesMappedOnOrganization;
    }
}
