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

package io.maestro3.agent.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.maestro3.agent.model.base.ShapeConfig;


@JsonInclude(JsonInclude.Include.NON_NULL)
public class VmwareShape extends ShapeConfig {

    private double units;

    public VmwareShape() {
    }

    public VmwareShape(String name, double units, int cpuCount, int memory, int storageGb) {
        super(name, cpuCount, storageGb, memory);
        this.units = units;
    }

    public void setUnits(double units) {
        this.units = units;
    }

    public double getUnits() {
        return units;
    }

}
