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

package io.maestro3.agent.model.disk;


public class StorageProfile {
    private String name;
    private String href;
    private long sizeInMb;
    private long usedMb;
    private boolean isDefault;

    public StorageProfile(String name, String href, long sizeInMb, long usedMb, boolean isDefault) {
        this.name = name;
        this.href = href;
        this.sizeInMb = sizeInMb;
        this.usedMb = usedMb;
        this.isDefault = isDefault;
    }

    public StorageProfile() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getHref() {
        return href;
    }

    public void setHref(String href) {
        this.href = href;
    }

    public long getSizeInMb() {
        return sizeInMb;
    }

    public void setSizeInMb(long sizeInMb) {
        this.sizeInMb = sizeInMb;
    }

    public long getUsedMb() {
        return usedMb;
    }

    public void setUsedMb(long usedMb) {
        this.usedMb = usedMb;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean aDefault) {
        isDefault = aDefault;
    }
}
