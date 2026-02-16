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

import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.disk.DiskModel;
import io.maestro3.sdk.internal.util.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathExpressionException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


public enum ResourceParser {
    OPERATION_SYSTEM() {
        @Override
        public void fillResourceData(XPath xpath, Document doc, VM vm) throws XPathExpressionException {
            XPathExpression expr = xpath.compile("//Vm/OperatingSystemSection/@osType");
            NodeList nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setOsType(nl.item(0).getNodeValue());
        }
    },
    CPU() {
        @Override
        public void fillResourceData(XPath xpath, Document doc, VM vm) throws XPathExpressionException {
            XPathExpression expr = xpath.compile("//Vm/VirtualHardwareSection/Item[ResourceType='3']/VirtualQuantity");
            NodeList nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setCpu(Integer.parseInt(nl.item(0).getTextContent()));
        }
    },
    NETWORK() {
        @Override
        public void fillResourceData(XPath xpath, Document doc, VM vm) throws XPathExpressionException {
            XPathExpression expr = xpath.compile("//Vm/VirtualHardwareSection/Item[ResourceType='10']/Connection/@ipAddress");
            NodeList nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            Node ipNode = nl.item(0);
            if (ipNode != null) {
                vm.setIpAddress(ipNode.getNodeValue());
            }
        }
    },
    STORAGE() {
        @Override
        public void fillResourceData(XPath xpath, Document doc, VM vm) throws XPathExpressionException {
            List<DiskModel> disks = new ArrayList<>();
            Map<String, DiskModel> idToDisk = new HashMap<>();
            vm.setAttachedDisks(disks);
            XPathExpression expr = xpath.compile("//Vm/VirtualHardwareSection/Item[ResourceType='17']");
            NodeList nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            int disksCount = nl.getLength();
            for (int i = 0; i < disksCount; i++) {
                Node diskNode = nl.item(i);
                DiskModel diskModel = new DiskModel();
                Node nestedDiskNode;

                expr = xpath.compile("ElementName");
                nestedDiskNode = (Node) expr.evaluate(diskNode, XPathConstants.NODE);
                diskModel.setDiskName(nestedDiskNode.getTextContent());

                expr = xpath.compile("InstanceID");
                nestedDiskNode = (Node) expr.evaluate(diskNode, XPathConstants.NODE);
                diskModel.setDiskAttachId(nestedDiskNode.getTextContent());

                expr = xpath.compile("VirtualQuantity");
                nestedDiskNode = (Node) expr.evaluate(diskNode, XPathConstants.NODE);
                String content = nestedDiskNode.getTextContent();
                long sizeInBytes = Long.parseLong(content);
                diskModel.setSizeInGb((int) (sizeInBytes / BYTES_IN_GB));

                expr = xpath.compile("HostResource/@storageProfileHref");
                nestedDiskNode = (Node) expr.evaluate(diskNode, XPathConstants.NODE);
                diskModel.setStorageProfileHref(nestedDiskNode.getNodeValue());

                expr = xpath.compile("HostResource/@disk");
                nestedDiskNode = (Node) expr.evaluate(diskNode, XPathConstants.NODE);
                if (nestedDiskNode != null && StringUtils.isNotBlank(nestedDiskNode.getNodeValue())) {
                    String diskHref = nestedDiskNode.getNodeValue();
                    String[] urlParts = diskHref.split("/");
                    String namedDiskId = urlParts[urlParts.length - 1];
                    diskModel.setNamedDiskId(DISK_ID_PREFIX + namedDiskId);
                    diskModel.setDiskHref(diskHref);
                    idToDisk.put(diskModel.getNamedDiskId(), diskModel);
                }
                disks.add(diskModel);
            }
            expr = xpath.compile("//Vm/VmSpecSection/DiskSection/DiskSettings/Disk");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            int namedDisksCount = nl.getLength();
            for (int i = 0; i < namedDisksCount; i++) {
                Node diskNode = nl.item(i);
                NamedNodeMap attributes = diskNode.getAttributes();
                if (attributes.getLength() == 0) {
                    continue;
                }
                Node volumeIdNode = attributes.getNamedItem("id");
                Node volumeNameNode = attributes.getNamedItem("name");
                DiskModel diskModel = idToDisk.get(volumeIdNode.getNodeValue());
                if (diskModel != null) {
                    diskModel.setDiskName(volumeNameNode.getNodeValue());

                }
            }
        }
    },
    MEMORY() {
        @Override
        public void fillResourceData(XPath xpath, Document doc, VM vm) throws XPathExpressionException {
            XPathExpression expr = xpath.compile("//Vm/VirtualHardwareSection/Item[ResourceType='4']/VirtualQuantity");
            NodeList nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setMemory(Integer.parseInt(nl.item(0).getTextContent()));
        }
    };

    private static final long BYTES_IN_GB = 1024 * 1024 * 1024L;
    private static final Logger LOG = LoggerFactory.getLogger(ResourceParser.class);
    public static final String DISK_ID_PREFIX = "urn:vcloud:disk:";

    public abstract void fillResourceData(XPath xpath, Document doc, VM vm) throws XPathExpressionException;

    public void fillResource(XPath xpath, Document doc, VM vm) {
        try {
            fillResourceData(xpath, doc, vm);
        } catch (Exception ex) {
            LOG.error(String.format("Error parsing resource %s, cause : ", name()), ex);
        }
    }
}
