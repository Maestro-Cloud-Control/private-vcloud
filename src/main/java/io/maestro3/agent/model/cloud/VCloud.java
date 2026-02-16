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

package io.maestro3.agent.model.cloud;

import io.maestro3.agent.model.VmwareShape;
import io.maestro3.agent.model.base.BaseAmqpRegion;
import io.maestro3.agent.model.base.PrivateCloudType;
import io.maestro3.agent.model.base.RabbitNotificationConfig;


public class VCloud extends BaseAmqpRegion<VmwareShape> {
    private String server;
    private String apiVersion;
    private String username;
    private String password;
    private boolean isInitScriptAvailable;
    private boolean isForceUndeploy;

    public VCloud() {
        super(PrivateCloudType.VMWARE);
    }

    public VCloud(String server, String apiVersion, String regionAlias, String username, String password,
                  boolean managementAvailable, RabbitNotificationConfig rabbitNotificationConfig, boolean isInitScriptAvailable) {
        super(PrivateCloudType.VMWARE);
        this.server = server;
        this.isInitScriptAvailable = isInitScriptAvailable;
        this.apiVersion = apiVersion;
        this.username = username;
        this.password = password;
        setRegionAlias(regionAlias);
        setManagementAvailable(managementAvailable);
        setRabbitNotificationConfig(rabbitNotificationConfig);
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getServer() {
        return server;
    }

    public VmwareShape resolveShapeByName(String name) {
        for (VmwareShape allowedShape : getAllowedShapes()) {
            if (allowedShape.getNameAlias().equalsIgnoreCase(name)) {
                return allowedShape;
            }
        }
        return null;
    }

    public boolean isInitScriptAvailable() {
        return isInitScriptAvailable;
    }

    public String getApiVersion() {
        return apiVersion;
    }

    public boolean isForceUndeploy() {
        return isForceUndeploy;
    }

    public void setForceUndeploy(boolean forceUndeploy) {
        isForceUndeploy = forceUndeploy;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }
}
