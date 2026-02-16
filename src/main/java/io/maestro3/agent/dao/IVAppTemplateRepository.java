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

package io.maestro3.agent.dao;

import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.template.VAppTemplate;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;


@Repository
public interface IVAppTemplateRepository extends MongoRepository<VAppTemplate, String>, IImageRepository {

    @Override
    default String findAlias(String tenant, String region, String id) {
        Optional<VAppTemplate> template = findById(id);
        return template.map(VAppTemplate::getAlias).orElse(null);
    }

    @Override
    default PrivateCloudType getCloud() {
        return PrivateCloudType.VMWARE;
    }

    VAppTemplate findByOrganizationIdAndCloudIdAndAlias(String organizationId, String cloudId, String name);

    VAppTemplate findByCloudIdAndNameAndIsPublic(String cloudId, String name, boolean isPublic);

    VAppTemplate findByCloudIdAndAliasAndIsPublic(String cloudId, String alias, boolean isPublic);

    VAppTemplate findByCloudIdAndVmwareId(String cloudId, String vmwareId);

    List<VAppTemplate> findByCloudId(String cloudId);
}
