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

package io.maestro3.agent.util;

import io.maestro3.sdk.v3.model.instance.SdkInstanceState;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;


public enum VmWareInstanceStatusMapper {

    RUNNING(Collections.singletonList(4), SdkInstanceState.RUNNING, Arrays.asList(SdkInstanceState.STARTING, SdkInstanceState.REBOOTING, SdkInstanceState.STOPPED, SdkInstanceState.UNKNOWN, null)),
    STOPPED(Arrays.asList(3, 8), SdkInstanceState.STOPPED, Arrays.asList(SdkInstanceState.STOPPING, SdkInstanceState.RUNNING, SdkInstanceState.UNKNOWN, null)),
    UNKNOWN(Collections.emptyList(), SdkInstanceState.UNKNOWN, Arrays.asList(SdkInstanceState.values()));

    private List<Integer> status;
    private SdkInstanceState sdkInstanceState;
    private List<SdkInstanceState> possiblePreviousStates;

    VmWareInstanceStatusMapper(List<Integer> status, SdkInstanceState sdkInstanceState, List<SdkInstanceState> possiblePreviousStates) {
        this.status = status;
        this.sdkInstanceState = sdkInstanceState;
        this.possiblePreviousStates = possiblePreviousStates;
    }

    public static SdkInstanceState fromStatus(int status) {
        for (VmWareInstanceStatusMapper value : values()) {
            for (Integer stateStatus : value.status) {
                if (stateStatus == status) {
                    return value.sdkInstanceState;
                }
            }
        }
        return SdkInstanceState.UNKNOWN;
    }

    public static boolean isPossibleState(SdkInstanceState currentState, SdkInstanceState previousState) {
        for (VmWareInstanceStatusMapper value : values()) {
            if (value.sdkInstanceState.equals(currentState) && value.possiblePreviousStates.contains(previousState)) {
                return true;
            }
        }
        return false;
    }

}
