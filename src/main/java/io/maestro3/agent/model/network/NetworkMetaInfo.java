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

package io.maestro3.agent.model.network;

import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.List;


public class NetworkMetaInfo {
    private NetworkType type;
    private String url;
    private NetworkMetaInfo parentNetwork;
    private int netMask;
    private List<Pair<String, String>> ipRanges = new ArrayList<>();
    private int ipInUseCount;

    public String getUrl() {
        return url;
    }

    public List<Pair<String, String>> getIpRanges() {
        return ipRanges;
    }

    public void setIpRanges(List<Pair<String, String>> ipRanges) {
        this.ipRanges = ipRanges;
    }

    public void withRange(String start, String end) {
        this.ipRanges.add(Pair.of(start, end));
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public NetworkMetaInfo getParentNetwork() {
        return parentNetwork;
    }

    public void setParentNetwork(NetworkMetaInfo parentNetwork) {
        this.parentNetwork = parentNetwork;
    }

    public int getNetMask() {
        return netMask;
    }

    public void setNetMask(int netMask) {
        this.netMask = netMask;
    }

    public int getIpInUseCount() {
        return ipInUseCount;
    }

    public void setIpInUseCount(int ipInUseCount) {
        this.ipInUseCount = ipInUseCount;
    }

    public NetworkType getType() {
        return type;
    }

    public void setType(NetworkType type) {
        this.type = type;
    }

    public enum NetworkType {
        EXTERNAL("ExternalNetwork"),
        ORG_NETWORK("OrgVdcNetwork");

        private final String xmlRootElement;

        NetworkType(String xmlRootElement) {
            this.xmlRootElement = xmlRootElement;
        }

        public String getXmlRootElement() {
            return xmlRootElement;
        }
    }
}
