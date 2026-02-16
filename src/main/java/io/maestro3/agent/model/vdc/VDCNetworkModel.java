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


public class VDCNetworkModel extends VDCResourceModel {
    private String parentUrl;

    public VDCNetworkModel() {
    }

    public VDCNetworkModel(String id, String name, String url) {
        super(id, name, url);
    }

    public VDCNetworkModel(String id, String name, String url, String parentUrl) {
        super(id, name, url);
        this.parentUrl = parentUrl;
    }

    public String getParentUrl() {
        return parentUrl;
    }

    public void setParentUrl(String parentUrl) {
        this.parentUrl = parentUrl;
    }
}
