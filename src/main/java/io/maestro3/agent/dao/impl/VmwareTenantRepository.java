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

package io.maestro3.agent.dao.impl;

import io.maestro3.agent.dao.BaseTenantDao;
import io.maestro3.agent.dao.IVmWareTenantRepository;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.vdc.Organization;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;


@Repository
@Primary
public class VmwareTenantRepository extends BaseTenantDao<Organization> implements IVmWareTenantRepository {

    @Autowired
    public VmwareTenantRepository(MongoTemplate template) {
        super(template, PrivateCloudType.VMWARE);
    }

    @Override
    public Organization findByOrganizationNameAndRegionId(String organizationName, String regionId) {
        Criteria criteria = Criteria.where("organizationName").is(organizationName)
            .and("regionId").is(regionId);
        return template.findOne(Query.query(criteria), Organization.class, COLLECTION);
    }
}
