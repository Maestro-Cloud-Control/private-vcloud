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


public class DiskModel {
    private String diskAttachId;
    private String namedDiskId;
    private String diskHref;
    private int sizeInGb;
    private String diskName;
    private String storageProfileName;
    private String storageProfileHref;

    public DiskModel() {
        //json
    }

    public String getDiskHref() {
        return diskHref;
    }

    public void setDiskHref(String diskHref) {
        this.diskHref = diskHref;
    }

    public String getNamedDiskId() {
        return namedDiskId;
    }

    public void setNamedDiskId(String namedDiskId) {
        this.namedDiskId = namedDiskId;
    }

    public String getDiskAttachId() {
        return diskAttachId;
    }

    public void setDiskAttachId(String diskAttachId) {
        this.diskAttachId = diskAttachId;
    }

    public String getDiskName() {
        return diskName;
    }

    public void setDiskName(String diskName) {
        this.diskName = diskName;
    }

    public int getSizeInGb() {
        return sizeInGb;
    }

    public void setSizeInGb(int sizeInGb) {
        this.sizeInGb = sizeInGb;
    }

    public String getStorageProfileName() {
        return storageProfileName;
    }

    public void setStorageProfileName(String storageProfileName) {
        this.storageProfileName = storageProfileName;
    }

    public String getStorageProfileHref() {
        return storageProfileHref;
    }

    public void setStorageProfileHref(String storageProfileHref) {
        this.storageProfileHref = storageProfileHref;
    }
}
