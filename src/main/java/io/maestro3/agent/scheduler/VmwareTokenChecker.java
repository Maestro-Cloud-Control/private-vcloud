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

import io.maestro3.agent.client.IVCloudHttpClient;
import io.maestro3.agent.model.base.PrivateCloudType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;


@Component
public class VmwareTokenChecker extends AbstractScheduler {

    private IVCloudHttpClient cloudHttpClient;

    @Autowired
    public VmwareTokenChecker(IVCloudHttpClient cloudHttpClient) {
        super(PrivateCloudType.VMWARE, false);
        this.cloudHttpClient = cloudHttpClient;
    }

    @Scheduled(cron = "${cron.verify.tokens}")
    public void executeSchedule() {
        super.executeSchedule();
    }

    public void execute() {
        start("Beginning to verify tokens");
        cloudHttpClient.verifyCachedTokens();
        end("Tokens verified");
    }

    @Override
    public String getScheduleTitle() {
        return "Verifying vmware tokens";
    }
}
