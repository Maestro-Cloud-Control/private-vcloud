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

package io.maestro3.agent.service.configuration.step.tenant;

import io.maestro3.agent.admin.AdminCommandPipeline;
import io.maestro3.agent.service.step.IPrivateStepProcessor;

public abstract class AbstractVmwareActivateTenantStepProcessor implements IPrivateStepProcessor {
    @Override
    public String getWizardType() {
        return AdminCommandPipeline.CONFIGURE_VMWARE_TENANT.getName();
    }

}
