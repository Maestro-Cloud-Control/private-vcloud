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
 */

package io.maestro3.agent.dao;

import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.ResourceTag;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.sdk.v3.model.instance.SdkInstanceState;

import java.util.Date;
import java.util.List;

public interface IVMRepositoryCustom {

    void updateDnsRecord(String vmId, String dnsRecord);

    /**
     * Atomically inserts or updates VM by vmId.
     * Uses setOnInsert for immutable fields (created only on insert).
     * Uses set for mutable fields (always updated).
     *
     * @param vm the VM to upsert
     * @return the saved/updated VM
     */
    VM upsertByVmId(VM vm);

    /**
     * Updates VM status fields. Used for start/stop/reboot/terminate operations.
     *
     * @param vmId the VM identifier
     * @param status the new status
     * @param updatedDate the update timestamp
     * @param waitingOperationEnd whether VM is waiting for operation to complete
     */
    void updateStatus(String vmId, SdkInstanceState status, Date updatedDate, boolean waitingOperationEnd);

    /**
     * Updates lost count for VM. Used when VM cannot be reached.
     *
     * @param vmId the VM identifier
     * @param lostCount the new lost count
     * @param updatedDate the update timestamp
     */
    void updateLostCount(String vmId, int lostCount, Date updatedDate);

    /**
     * Updates tags and attached disks for VM.
     *
     * @param vmId the VM identifier
     * @param tags the new tags
     * @param disks the new attached disks
     * @param updatedDate the update timestamp
     */
    void updateTagsAndDisks(String vmId, List<ResourceTag> tags, List<DiskModel> disks, Date updatedDate);

    /**
     * Updates VM with data from provider. Does not overwrite internal fields like tags, dns, groupIdentifier.
     *
     * @param vmId the VM identifier
     * @param status the new status
     * @param ipAddress the IP address
     * @param cpu the CPU count
     * @param memory the memory in MB
     * @param attachedDisks the attached disks
     * @param updatedDate the update timestamp
     * @param instanceRunSuccess whether instance run was successful
     */
    void updateFromProvider(String vmId, SdkInstanceState status, String ipAddress,
                            int cpu, int memory, List<DiskModel> attachedDisks,
                            Date updatedDate, boolean instanceRunSuccess);
}
