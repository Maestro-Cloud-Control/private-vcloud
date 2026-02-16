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

import io.maestro3.agent.client.VCloudDirectorApiConstants;
import io.maestro3.agent.exception.M3PrivateAgentException;
import io.maestro3.agent.exception.XMLParsingException;
import io.maestro3.agent.model.VM;
import io.maestro3.agent.model.base.ResourceTag;
import io.maestro3.agent.model.catalogue.Catalog;
import io.maestro3.agent.model.catalogue.CatalogItemModel;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.model.disk.Disk;
import io.maestro3.agent.model.disk.StorageProfile;
import io.maestro3.agent.model.disk.VmWareDiskStatus;
import io.maestro3.agent.model.network.NetworkMetaInfo;
import io.maestro3.agent.model.template.TemplateState;
import io.maestro3.agent.model.template.VAppTemplate;
import io.maestro3.agent.model.vapp.VApp;
import io.maestro3.agent.model.vapp.VMModel;
import io.maestro3.agent.model.vdc.Organization;
import io.maestro3.agent.model.vdc.OrganizationResourceModel;
import io.maestro3.agent.model.vdc.VDC;
import io.maestro3.agent.model.vdc.VDCNetworkModel;
import io.maestro3.agent.model.vdc.VDCResourceModel;
import io.maestro3.sdk.internal.util.DateUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathFactory;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import static io.maestro3.agent.client.VCloudDirectorApiConstants.BYTES_IN_GB;
import static io.maestro3.agent.client.VCloudDirectorApiConstants.MB_IN_GB;
import static io.maestro3.agent.client.VCloudDirectorApiConstants.VAPP_TEMPLATE_RESOURCE_TYPE;


public final class XMLParseUtils {

    public static final String NETWORK_ID_FORMAT = "urn:vcloud:network:%s";
    public static final String VM_ID_FORMAT = "urn:vcloud:vm:%s";
    public static final String VAPP_UUID_PREFIX = "urn:vcloud:vapp:";

    public static final String ORG_ROOT = "Org";
    public static final String VDC_ROOT = "Vdc";
    public static final String NETWORK_ROOT = "OrgVdcNetwork";
    public static final String METADATA_STRING_TYPE = "MetadataStringValue";

    private static final Logger LOG = LoggerFactory.getLogger(XMLParseUtils.class);

    public static final String UNKNOWN = "UNKNOWN";

    public static DocumentBuilder newBuilder() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""); // Compliant
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, ""); // compliant
        return factory.newDocumentBuilder();
    }

    public static VM parseVMResponse(Organization organization, String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            VM vm = new VM();

            XPathExpression expr = xpath.compile("//Vm/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setUrl(nl.item(0).getNodeValue());

            expr = xpath.compile("//Vm/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//Vm/@id");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setVmId(nl.item(0).getNodeValue());

            expr = xpath.compile("//Vm/@status");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vm.setStatus(VmWareInstanceStatusMapper.fromStatus(Integer.parseInt(nl.item(0).getNodeValue())));

            expr = xpath.compile("//Vm/DateCreated");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String dateCreatedNodeValue = nl.item(0).getFirstChild().getNodeValue();
            Date dateCreated = DateUtils.parseDate(dateCreatedNodeValue, DateUtils.CADF_FORMAT_TIME);
            vm.setCreatedDate(dateCreated);

            expr = xpath.compile("//Vm/VmSpecSection");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl.getLength() > 0) {
                expr = xpath.compile("//Vm/VmSpecSection/OsType");
                nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
                vm.setOsType(nl.getLength() > 0
                    ? (nl.item(0).getFirstChild().getNodeValue())
                    : UNKNOWN);

                expr = xpath.compile("//Vm/VmSpecSection/VirtualCpuType");
                nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
                vm.setVirtualCpuType(nl.item(0).getFirstChild().getNodeValue());

            } else {
                vm.setOsType(UNKNOWN);
                vm.setVirtualCpuType(UNKNOWN);
            }
            for (ResourceParser parser : ResourceParser.values()) {
                parser.fillResource(xpath, doc, vm);
            }

            expr = xpath.compile("//Vm/Description");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl.getLength() != 0) {
                Node firstChild = nl.item(0).getFirstChild();
                vm.setDescription(firstChild == null ? "" : firstChild.getNodeValue());
            }
            vm.setOrganizationId(organization.getId());
            vm.setCloudId(organization.getRegionId());
            return vm;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static String excludeDetachedDisk(String sourceVnXml, String volAttachId) {
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(sourceVnXml)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();
            XPathExpression expr = xpath.compile("//Vm/VirtualHardwareSection/Item[ResourceType='17']");
            NodeList nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            int disksCount = nl.getLength();
            for (int i = 0; i < disksCount; i++) {
                expr = xpath.compile("//Vm/VirtualHardwareSection/Item[ResourceType='17']/InstanceID");
                nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
                Element item = (Element) nl.item(i);
                if (volAttachId.equalsIgnoreCase(item.getTextContent())) {
                    item = (Element) item.getParentNode();
                    item.getParentNode().removeChild(item);
                    break;
                }
            }
            for (int i = 0; i < disksCount; i++) {
                expr = xpath.compile("//Vm/VmSpecSection/DiskSection/DiskSettings/DiskId");
                nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
                Element item = (Element) nl.item(i);
                if (volAttachId.equalsIgnoreCase(item.getTextContent())) {
                    item = (Element) item.getParentNode();
                    item.getParentNode().removeChild(item);
                    break;
                }
            }
            return getStringFromDocument(doc);
        } catch (Exception e) {
            LOG.error("Failed to remove disk info from vm xml", e);
            throw new M3PrivateAgentException("Failed to process request");
        }
    }

    private static String getStringFromDocument(Document doc) {
        try {
            DOMSource domSource = new DOMSource(doc);
            StringWriter writer = new StringWriter();
            StreamResult result = new StreamResult(writer);
            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            Transformer transformer = tf.newTransformer();
            transformer.transform(domSource, result);
            return writer.toString();
        } catch (TransformerException e) {
            LOG.error("Failed to transform document to xml", e);
            throw new M3PrivateAgentException("Failed to process request");
        }
    }

    public static String resizeSystemDisk(String xml, long newStorageKb) {
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xml)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//*[local-name()='Item'][*[local-name()='ResourceType']='17']");
            NodeList disks = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (disks.getLength() == 0) {
                throw new M3PrivateAgentException("No disk found in VirtualHardwareSection.");
            }

            Element disk = (Element) disks.item(0);
            long newBytes = newStorageKb * 1024;

            NodeList vq = disk.getElementsByTagNameNS("*", "VirtualQuantity");
            if (vq.getLength() > 0) {
                vq.item(0).setTextContent(String.valueOf(newBytes));
            }

            NodeList vqu = disk.getElementsByTagNameNS("*", "VirtualQuantityUnits");
            if (vqu.getLength() > 0) {
                vqu.item(0).setTextContent("byte");
            }

            NodeList hostResList = disk.getElementsByTagNameNS("*", "HostResource");
            if (hostResList.getLength() > 0) {
                Element hostRes = (Element) hostResList.item(0);
                hostRes.setAttribute("vcloud:capacity", String.valueOf(newStorageKb));
            }

            return getStringFromDocument(doc);
        } catch (Exception e) {
            throw new M3PrivateAgentException("Failed to resize disk", e);
        }
    }

    public static String extractTaskStatus(String taskXml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document doc = factory.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(taskXml)));
            Element task = doc.getDocumentElement();
            return task.getAttribute("status");
        } catch (Exception e) {
            throw new M3PrivateAgentException("Failed to parse task status", e);
        }
    }

    public static String extractTaskHref(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xml)));

            Element root = doc.getDocumentElement();
            if ("Task".equals(root.getLocalName())) {
                return root.getAttribute("href");
            } else {
                throw new M3PrivateAgentException("Unexpected root element: " + root.getTagName());
            }
        } catch (Exception e) {
            throw new M3PrivateAgentException("Failed to extract Task href", e);
        }
    }

    public static VApp parseVAppResponse(Organization organization, String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            VApp vApp = new VApp();

            XPathExpression expr = xpath.compile("//VApp/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vApp.setUrl(nl.item(0).getNodeValue());

            expr = xpath.compile("//VApp/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vApp.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//VApp/@id");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vApp.setvAppId(nl.item(0).getNodeValue());

            expr = xpath.compile("//VApp/Description");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            Node descriptionNode = nl.item(0);
            String description = "";
            if (descriptionNode != null) {
                Node firstChild = descriptionNode.getFirstChild();
                description = firstChild != null ? firstChild.getNodeValue() : "";
            }
            vApp.setDescription(description);

            expr = xpath.compile("//VApp/DateCreated");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String dateCreatedNodeValue = nl.item(0).getFirstChild().getNodeValue();
            Date dateCreated = DateUtils.parseDate(dateCreatedNodeValue, DateUtils.CADF_FORMAT_TIME);
            vApp.setDateCreated(dateCreated);

            expr = xpath.compile("//VApp/Children/Vm");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            List<VMModel> vms = new ArrayList<>();
            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                String vmId = item.getNamedItem(VCloudDirectorApiConstants.ID).getNodeValue();
                String vmUrl = item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                String vmName = item.getNamedItem(VCloudDirectorApiConstants.NAME) != null
                    ? item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue()
                    : null;
                vms.add(new VMModel(vmId, vmUrl, vmName));
            }
            vApp.setVms(vms);
            vApp.setOrganizationId(organization.getId());
            vApp.setCloudId(organization.getRegionId());
            return vApp;
        } catch (Exception ex) {
            throw new M3PrivateAgentException("Failed to parse response. ", ex);
        }
    }

    public static List<VApp> parseVAppRecordQuery(String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//QueryResultRecords/VAppRecord");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            List<VApp> records = new ArrayList<>();
            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                String href = item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                String[] split = href.split("/");
                String id = split[split.length - 1].replace("vapp-", VAPP_UUID_PREFIX);
                VApp vApp = new VApp();
                vApp.setUrl(href);
                vApp.setvAppId(id);
                records.add(vApp);
            }
            return records;
        } catch (
            Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return new ArrayList<>();
        }
    }

    public static void populate(String vdcData, String catalogResponse, Organization organization) {
        NodeList nl;
        try {
            List<OrganizationResourceModel> vdcModels = new ArrayList<>();
            List<OrganizationResourceModel> catalogues = new ArrayList<>();

            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(vdcData)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//QueryResultRecords/OrgVdcRecord");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                vdcModels.add(new OrganizationResourceModel(organization.getId(), item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue(),
                    item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue()));
            }

            doc = builder.parse(new InputSource(new StringReader(catalogResponse)));
            expr = xpath.compile("//QueryResultRecords/CatalogRecord");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                catalogues.add(new OrganizationResourceModel(organization.getId(), item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue(),
                    item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue()));
            }
            organization.setVdcs(vdcModels);
            organization.setCatalogs(catalogues);
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
        }
    }

    public static List<VAppTemplate> parseTemplates(String templatesResponse) {
        NodeList nl;
        try {
            List<VAppTemplate> templates = new ArrayList<>();

            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(templatesResponse)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//QueryResultRecords/VAppTemplateRecord");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                String href = item.getNamedItem("href").getNodeValue();
                String[] urlParts = href.split("vappTemplate-");
                String templateId = urlParts[urlParts.length - 1];
                String[] orgUrlParts = item.getNamedItem("org").getNodeValue().split("/");
                String orgId = orgUrlParts[orgUrlParts.length - 1];
                VAppTemplate template = new VAppTemplate();
                template.setName(item.getNamedItem("name").getNodeValue());
                template.setVmwareId("urn:vcloud:vapptemplate:" + templateId);
                template.setCatalogName(item.getNamedItem("catalogName").getNodeValue());
                template.setHref(href);
                template.setOrganizationId(orgId);
                Date dateCreated = DateUtils.parseDate(item.getNamedItem("creationDate").getNodeValue(), DateUtils.CADF_FORMAT_TIME);
                template.setDateCreated(dateCreated);
                template.setPublic(Boolean.parseBoolean(item.getNamedItem("isPublished").getNodeValue()));
                templates.add(template);
            }
            return templates;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return Collections.emptyList();
        }
    }

    public static VDC parseVDC(Organization organization, String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            VDC vdc = new VDC();

            XPathExpression expr = xpath.compile("//Vdc/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vdc.setUrl(nl.item(0).getNodeValue());

            expr = xpath.compile("//Vdc/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vdc.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//Vdc/@id");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vdc.setVmwareId(nl.item(0).getNodeValue());

            expr = xpath.compile("//Vdc/IsEnabled");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vdc.setEnabled(Boolean.parseBoolean(nl.item(0).getTextContent()));

            expr = xpath.compile("//Vdc/AvailableNetworks/Network");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            List<VDCNetworkModel> networks = new ArrayList<>();

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap attributes = nl.item(i).getAttributes();
                String name = attributes.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue();
                String href = attributes.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                VDCNetworkModel vdcResource = new VDCNetworkModel(buildIdFromHref(href, NETWORK_ID_FORMAT, 0),
                    name, href);
                networks.add(vdcResource);
            }

            vdc.setNetworks(networks);

            expr = xpath.compile("//Vdc/ResourceEntities/ResourceEntity");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            List<VDCResourceModel> vApps = new ArrayList<>();
            List<VDCResourceModel> vAppTemplates = new ArrayList<>();
            List<VDCResourceModel> disks = new ArrayList<>();
            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                VDCResourceModel vdcResource = new VDCResourceModel(item.getNamedItem(VCloudDirectorApiConstants.ID).getNodeValue(),
                    item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue(),
                    item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue());
                switch (item.getNamedItem(VCloudDirectorApiConstants.TYPE).getNodeValue()) {
                    case VCloudDirectorApiConstants.VAPP_RESOURCE_TYPE: {
                        vApps.add(vdcResource);
                        break;
                    }
                    case VCloudDirectorApiConstants.VAPP_TEMPLATE_RESOURCE_TYPE: {
                        vAppTemplates.add(vdcResource);
                        break;
                    }
                    case VCloudDirectorApiConstants.DISK_RESOURCE_TYPE: {
                        disks.add(vdcResource);
                        break;
                    }
                    default:
                        break;
                }
            }
            vdc.setvApps(vApps);
            vdc.setvAppTemplates(vAppTemplates);
            vdc.setDisks(disks);

            expr = xpath.compile("//Vdc/VdcStorageProfiles/VdcStorageProfile");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            List<VDCResourceModel> storageProfiles = new ArrayList<>();

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                VDCResourceModel vdcResource = new VDCResourceModel(item.getNamedItem(VCloudDirectorApiConstants.ID).getNodeValue(),
                    item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue(),
                    item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue());
                storageProfiles.add(vdcResource);
            }
            vdc.setStorageProfile(storageProfiles);

            vdc.setOrganizationId(organization.getId());
            vdc.setCloudId(organization.getRegionId());
            return vdc;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    private static String buildIdFromHref(String href, String format, int prefix) {
        String[] splittedHref = href.split("/");
        String id = splittedHref[splittedHref.length - 1];
        id = id.substring(prefix);
        return String.format(format, id);
    }

    public static Catalog parseCatalogue(String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            Catalog catalog = new Catalog();

            XPathExpression expr = xpath.compile("//Catalog/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            catalog.setHref(nl.item(0).getNodeValue());

            expr = xpath.compile("//Catalog/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            catalog.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//Catalog/@id");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            catalog.setVmWareId(nl.item(0).getNodeValue());

            expr = xpath.compile("//Catalog/IsPublished");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            catalog.setPublic(Boolean.parseBoolean(nl.item(0).getFirstChild().getNodeValue()));


            expr = xpath.compile("//Catalog/CatalogItems/CatalogItem");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            List<CatalogItemModel> resources = new ArrayList<>();

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap attributes = nl.item(i).getAttributes();
                if (attributes.getLength() == 0) {
                    continue;
                }
                CatalogItemModel vdcResource = new CatalogItemModel(attributes.getNamedItem(VCloudDirectorApiConstants.ID).getNodeValue(),
                    attributes.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue(),
                    attributes.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue(),
                    //to understand if this resource is template we need to make two more API calls
                    null, false);
                resources.add(vdcResource);
            }

            catalog.setCatalogueResources(resources);
            return catalog;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static void populateCatalogueResource(String data, CatalogItemModel catalogItemModel) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//CatalogItem/Entity/@type");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            catalogItemModel.setTemplate(VAPP_TEMPLATE_RESOURCE_TYPE.equals(nl.item(0).getNodeValue()));

            expr = xpath.compile("//CatalogItem/Entity/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            catalogItemModel.setRealResourceUrl(nl.item(0).getNodeValue());
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
        }
    }

    public static VAppTemplate parseVAppTemplateResponse(VCloud vCloud, Organization organizationNullable, Catalog catalog, String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            VAppTemplate vAppTemplate = new VAppTemplate();

            XPathExpression expr = xpath.compile("//VAppTemplate/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vAppTemplate.setHref(nl.item(0).getNodeValue());

            expr = xpath.compile("//VAppTemplate/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vAppTemplate.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//VAppTemplate/@id");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            vAppTemplate.setVmwareId(nl.item(0).getNodeValue());

            expr = xpath.compile("//VAppTemplate/DateCreated");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String dateCreatedNodeValue = nl.item(0).getFirstChild().getNodeValue();
            Date dateCreated = DateUtils.parseDate(dateCreatedNodeValue, DateUtils.CADF_FORMAT_TIME);
            vAppTemplate.setDateCreated(dateCreated);

            expr = xpath.compile("//VAppTemplate/NetworkConfigSection/NetworkConfig/@networkName");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            Node item1 = nl.item(0);
            if (item1 != null) {
                vAppTemplate.setNetworkName(item1.getNodeValue());
            }

            expr = xpath.compile("//VAppTemplate/Children/Vm");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            if (nl.getLength() > 1) {
                //we support only templates with one vm
                return null;
            }
            NamedNodeMap item = nl.item(0).getAttributes();
            vAppTemplate.setVmHref(item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue());

            vAppTemplate.setCloudId(vCloud.getId());
            if (organizationNullable != null) {
                vAppTemplate.setOrganizationId(organizationNullable.getId());
                vAppTemplate.setPublic(false);
            } else {
                vAppTemplate.setPublic(true);
            }
            vAppTemplate.setCatalogId(catalog.getId());
            vAppTemplate.setCatalogName(catalog.getName());
            vAppTemplate.setState(TemplateState.AVAILABLE);
            return vAppTemplate;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static Disk parseDisk(Organization organization, String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            Disk disk = new Disk();

            XPathExpression expr = xpath.compile("//Disk/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            disk.setUrl(nl.item(0).getNodeValue());

            expr = xpath.compile("//Disk/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            disk.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//Disk/@status");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            disk.setStatus(VmWareDiskStatus.fromStatus(Integer.parseInt(nl.item(0).getNodeValue())));

            expr = xpath.compile("//Disk/@size");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl == null || nl.item(0) == null) {
                expr = xpath.compile("//Disk/@sizeMb");
                nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
                disk.setSizeInGB((int) (Long.parseLong(nl.item(0).getNodeValue()) / MB_IN_GB));
            } else {
                disk.setSizeInGB((int) (Long.parseLong(nl.item(0).getNodeValue()) / BYTES_IN_GB));
            }

            expr = xpath.compile("//Disk/@id");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            disk.setVmId(nl.item(0).getNodeValue());

            disk.setOrganizationId(organization.getId());
            disk.setCloudId(organization.getRegionId());
            return disk;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static StorageProfile parseStorageProfile(String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            StorageProfile profile = new StorageProfile();

            XPathExpression expr = xpath.compile("//VdcStorageProfile/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            profile.setHref(nl.item(0).getNodeValue());

            expr = xpath.compile("//VdcStorageProfile/@name");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            profile.setName(nl.item(0).getNodeValue());

            expr = xpath.compile("//VdcStorageProfile/Limit");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String limit = nl.item(0).getFirstChild().getNodeValue();
            profile.setSizeInMb(Long.parseLong(limit));

            expr = xpath.compile("//VdcStorageProfile/StorageUsedMB");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String used = nl.item(0).getFirstChild().getNodeValue();
            profile.setUsedMb(Long.parseLong(used));

            expr = xpath.compile("//VdcStorageProfile/Default");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String isDefault = nl.item(0).getFirstChild().getNodeValue();
            profile.setDefault(Boolean.parseBoolean(isDefault));

            return profile;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static String getOrganizationHref(String organizationName, String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//OrgList/Org");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                if (Objects.equals(organizationName, item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue())) {
                    return item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                }
            }
            return null;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static List<Organization> getOrganizations(String data) {
        NodeList nl;
        List<Organization> orgs = new ArrayList<>();
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//OrgList/Org");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                String orgName = item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue();
                String orgHref = item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                String[] urlParts = orgHref.split("/");
                String orgId = urlParts[urlParts.length - 1];
                Organization availableOrganization = new Organization();
                availableOrganization.setOrganizationName(orgName);
                availableOrganization.setOrganizationHref(orgHref);
                availableOrganization.setOrganizationId(orgId);
                orgs.add(availableOrganization);
            }
            return orgs;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return orgs;
        }
    }

    public static void updateDiskStatus(String data, Disk diskFromProvider) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//Vms/VmReference");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            if (nl.getLength() > 0) {
                //working as we have this disk attached only to one vm
                NamedNodeMap attributes = nl.item(0).getAttributes();
                String href = attributes.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                diskFromProvider.setVmWareVMId(buildIdFromHref(href, VM_ID_FORMAT, 3));
            }
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            throw new XMLParsingException("Failed to parse response: " + ex.getMessage());
        }
    }

    public static List<ResourceTag> parseTags(String data) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();
            XPathExpression expr = xpath.compile("//Metadata/MetadataEntry");
            XPathExpression tagValueExpr = xpath.compile("//Metadata/MetadataEntry/TypedValue/Value");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            NodeList tagValueNodes = (NodeList) tagValueExpr.evaluate(doc, XPathConstants.NODESET);
            List<ResourceTag> tags = new ArrayList<>();
            if (nl != null && nl.getLength() > 0) {
                for (int i = 0; i < nl.getLength(); i++) {
                    Element childNodes = ((Element) nl.item(i));
                    String key = childNodes.getElementsByTagName("Key").item(0)
                        .getFirstChild()
                        .getNodeValue();
                    NodeList typedValue = childNodes.getElementsByTagName("TypedValue");
                    Node valueItem = typedValue.item(0);
                    Node tagTypeNode = valueItem.getAttributes().getNamedItem("xsi:type");
                    String tagType = tagTypeNode.getNodeValue();
                    String tagValue = tagValueNodes.item(i)
                        .getFirstChild()
                        .getNodeValue();
                    if (METADATA_STRING_TYPE.equals(tagType)) {
                        tags.add(new ResourceTag(key, tagValue));
                    }
                }
            }
            return tags;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            throw new XMLParsingException("Failed to parse response: " + ex.getMessage());
        }
    }

    public static boolean isAvailable(String data, String resource) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(data)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//" + resource + "/@status");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl.item(0) == null) {
                return true;
            }
            return Integer.parseInt(nl.item(0).getNodeValue()) == 1;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            throw new XMLParsingException("Failed to parse response: " + ex.getMessage());
        }
    }

    public static NetworkMetaInfo parseNetwork(String response) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(response)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            NetworkMetaInfo data = new NetworkMetaInfo();


            XPathExpression expr = xpath.compile("//" + NetworkMetaInfo.NetworkType.EXTERNAL.getXmlRootElement());
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl != null && nl.item(0) != null) {
                data.setType(NetworkMetaInfo.NetworkType.EXTERNAL);
            } else {
                expr = xpath.compile("//" + NetworkMetaInfo.NetworkType.ORG_NETWORK.getXmlRootElement());
                nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
                if (nl != null && nl.item(0) != null) {
                    data.setType(NetworkMetaInfo.NetworkType.ORG_NETWORK);
                } else {
                    throw new XMLParsingException("Unknown network type");
                }
            }

            expr = xpath.compile("//" + data.getType().getXmlRootElement() + "/Configuration/ParentNetwork/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl != null && nl.item(0) != null && nl.item(0).getNodeValue() != null) {
                NetworkMetaInfo parent = new NetworkMetaInfo();
                parent.setUrl(nl.item(0).getNodeValue());
                data.setParentNetwork(parent);
            }

            expr = xpath.compile("//" + data.getType().getXmlRootElement() + "/Configuration/IpScopes/IpScope/SubnetPrefixLength");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            data.setNetMask(Integer.parseInt(nl.item(0).getFirstChild().getNodeValue()));

            expr = xpath.compile("//" + data.getType().getXmlRootElement() + "/Configuration/IpScopes/IpScope/IpRanges/IpRange");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl != null && nl.getLength() > 0) {
                for (int i = 0; i < nl.getLength(); i++) {
                    Element childNodes = ((Element) nl.item(i));
                    String startAddress = childNodes.getElementsByTagName("StartAddress").item(0)
                        .getFirstChild()
                        .getNodeValue();
                    String endAddress = childNodes.getElementsByTagName("EndAddress").item(0)
                        .getFirstChild()
                        .getNodeValue();
                    data.withRange(startAddress, endAddress);
                }
            }

            expr = xpath.compile("//" + data.getType().getXmlRootElement() + "/Configuration/IpScopes/IpScope/AllocatedIpAddresses/IpAddress");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            if (nl != null && nl.getLength() > 0) {
                data.setIpInUseCount(nl.getLength());
            }

            return data;
        } catch (Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return null;
        }
    }

    public static List<Disk> parseDisks(VCloud vCloud, Organization organization, String disks) {
        NodeList nl;
        try {
            DocumentBuilder builder = newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(disks)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//QueryResultRecords/DiskRecord");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            List<Disk> records = new ArrayList<>();
            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap item = nl.item(i).getAttributes();
                String href = item.getNamedItem(VCloudDirectorApiConstants.HREF).getNodeValue();
                String name = item.getNamedItem(VCloudDirectorApiConstants.NAME).getNodeValue();
                String sizeMb = item.getNamedItem(VCloudDirectorApiConstants.SIZE_MB).getNodeValue();
                String attachedCount = item.getNamedItem(VCloudDirectorApiConstants.ATTACHED_COUNT).getNodeValue();
                String[] split = href.split("/");
                String id = ResourceParser.DISK_ID_PREFIX + split[split.length - 1];
                Disk disk = new Disk();
                disk.setCloudId(vCloud.getId());
                disk.setOrganizationId(organization.getOrganizationId());
                disk.setName(name);
                disk.setVmId(id);
                disk.setUrl(href);
                disk.setSizeInGB(Integer.parseInt(sizeMb) / 1024);
                disk.setAttachCount(Integer.parseInt(attachedCount));
                records.add(disk);
            }
            return records;
        } catch (
            Exception ex) {
            LOG.error("Failed to parse response: {}", ex.getMessage(), ex);
            return new ArrayList<>();
        }
    }

    private XMLParseUtils() {
    }
}
