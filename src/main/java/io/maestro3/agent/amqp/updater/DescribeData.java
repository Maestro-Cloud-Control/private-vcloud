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

package io.maestro3.agent.amqp.updater;

import java.util.Objects;


public class DescribeData {

    private String id;
    private String cloud;
    private String organization;
    private String href;
    private int counter;

    public DescribeData(String id, String cloud, String organization, String href, int counter) {
        this.id = id;
        this.cloud = cloud;
        this.organization = organization;
        this.href = href;
        this.counter = counter;
    }

    public String getId() {
        return id;
    }

    public String getCloud() {
        return cloud;
    }

    public String getOrganization() {
        return organization;
    }

    public String getHref() {
        return href;
    }

    public int getCounter() {
        return counter;
    }

    public void increaseCounterByOne() {
        this.counter += 1;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DescribeData that = (DescribeData) o;
        return id.equals(that.id) &&
                cloud.equals(that.cloud) &&
                organization.equals(that.organization);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, cloud, organization);
    }
}
