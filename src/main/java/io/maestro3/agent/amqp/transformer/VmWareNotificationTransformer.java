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

package io.maestro3.agent.amqp.transformer;

import io.maestro3.agent.amqp.IntegrationChannels;
import io.maestro3.agent.amqp.PrivateAgentAmqpConstants;
import io.maestro3.agent.amqp.VMWareEvent;
import io.maestro3.agent.amqp.tracker.IAmqpMessageTracker;
import io.maestro3.agent.dao.INativeEventDao;
import io.maestro3.agent.model.base.NativeAuditEvent;
import io.maestro3.agent.util.XMLParseUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.integration.annotation.Transformer;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.messaging.Message;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.w3c.dom.Document;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathFactory;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Date;
import java.util.UUID;


@Component
public class VmWareNotificationTransformer {

    private static final Logger LOG = LoggerFactory.getLogger(VmWareNotificationTransformer.class);

    public static final String MESSAGE_REL_ATTRIBUTE = "rel";
    public static final String MESSAGE_ID_ATTRIBUTE = "id";
    public static final String MESSAGE_TYPE_ATTRIBUTE = "type";
    public static final String MESSAGE_NAME_ATTRIBUTE = "name";
    public static final String ENTITY_NODE_TYPE = "entity";
    public static final String UP_NODE_TYPE = "up";

    public static final String API_ENTITY_ENDPOINT = "/api/entity/";

    private final IAmqpMessageTracker tracker;
    private final INativeEventDao eventDao;

    @Value("${agent.tomcat.max-native-event-size}")
    private DataSize maxRequestSize;

    @Autowired
    public VmWareNotificationTransformer(IAmqpMessageTracker tracker,
                                         INativeEventDao eventDao) {
        this.eventDao = eventDao;
        this.tracker = tracker;
    }

    @Transformer(inputChannel = IntegrationChannels.Inbound.VMWARE,
        outputChannel = IntegrationChannels.Inbound.VMWARE_DESCRIBER)
    public Message<?> transform(Message<byte[]> message,
                                @Header(value = "amqp_contentEncoding", required = false) String encoding,
                                @Header(value = "amqp_consumerQueue", required = false) String queue,
                                @Header(value = PrivateAgentAmqpConstants.REGION_ID, required = false) String regionid,
                                @Header(value = "notification.type", required = false) String notificationType) {
        tracker.trackReceive(regionid, queue);
        byte[] bytePayload = message.getPayload();
        String stringPayload = handleEvent(regionid, bytePayload, encoding);

        NodeList nl;
        try {
            if (stringPayload == null) {
                throw new IllegalArgumentException("Payload cannot be null.");
            }
            DocumentBuilder builder = XMLParseUtils.newBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(stringPayload)));
            XPathFactory xPathfactory = XPathFactory.newInstance();
            XPath xpath = xPathfactory.newXPath();

            XPathExpression expr = xpath.compile("//Notification/@type");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String type = nl.item(0).getNodeValue();

            //currently not used - solve issue with wrong message format
//            expr = xpath.compile("//Notification/Timestamp");
//            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
//            String dateCreatedNodeValue = nl.item(0).getFirstChild().getNodeValue();
//            Date date = DATE_FORMAT.parse(dateCreatedNodeValue);

            expr = xpath.compile("//Notification/Link/@href");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);
            String cloudServer = nl.item(0).getNodeValue().replace(API_ENTITY_ENDPOINT, "");

            expr = xpath.compile("//Notification/EntityLink");
            nl = (NodeList) expr.evaluate(doc, XPathConstants.NODESET);

            String entityId = null;
            String entityType = null;
            String organization = null;
            for (int i = 0; i < nl.getLength(); i++) {
                NamedNodeMap attributes = nl.item(i).getAttributes();
                if (attributes.getLength() == 0) {
                    continue;
                }
                if (ENTITY_NODE_TYPE.equals(attributes.getNamedItem(MESSAGE_REL_ATTRIBUTE).getNodeValue())) {
                    entityId = attributes.getNamedItem(MESSAGE_ID_ATTRIBUTE).getNodeValue();
                    entityType = attributes.getNamedItem(MESSAGE_TYPE_ATTRIBUTE).getNodeValue();
                }
                if (UP_NODE_TYPE.equals(attributes.getNamedItem(MESSAGE_REL_ATTRIBUTE).getNodeValue())) {
                    organization = attributes.getNamedItem(MESSAGE_NAME_ATTRIBUTE).getNodeValue();
                }
            }
            return MessageBuilder.withPayload(new VMWareEvent(cloudServer, organization, type, entityId, entityType, null))
                .copyHeaders(message.getHeaders()).build();
        } catch (Exception ex) {
            LOG.error("Failed to parse message: {}", ex.getMessage(), ex);
            return null;
        }
    }

    private String handleEvent(String regionid, byte[] bytes, String encoding) {
        try {
            String trackID = UUID.randomUUID().toString();
            String stringPayload;
            if (bytes.length > maxRequestSize.toBytes()) {
                LOG.warn("Request size limit exceeded for the request: {}", trackID);
                stringPayload = extractStringData(Arrays.copyOf(bytes, (int) maxRequestSize.toBytes()), encoding);
                if (stringPayload != null) {
                    NativeAuditEvent event = new NativeAuditEvent(trackID, regionid, new Date(), stringPayload, false);
                    eventDao.save(event);
                    return null;
                }
            }
            stringPayload = extractStringData(bytes, encoding);
            if (stringPayload != null) {
                NativeAuditEvent event = new NativeAuditEvent(trackID, regionid, new Date(), stringPayload, true);
                eventDao.save(event);
            }
            return stringPayload;
        } catch (Exception ex) {
            LOG.error("Failed to save native event: {}", ex.getMessage(), ex);
            return null;
        }
    }

    private String extractStringData(byte[] bytes, String encoding) throws UnsupportedEncodingException {
        try {
            return new String(bytes, encoding);
        } catch (UnsupportedEncodingException e) {
            if (!StandardCharsets.ISO_8859_1.toString().equals(encoding)) {
                return extractStringData(bytes, StandardCharsets.ISO_8859_1.toString());
            }
            LOG.error("Failed to parse native event: {}", e.getMessage(), e);
            return null;
        }
    }
}
