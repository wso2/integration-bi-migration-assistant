/*
 *  Copyright (c) 2026, WSO2 LLC. (http://www.wso2.com).
 *
 *  WSO2 LLC. licenses this file to you under the Apache License,
 *  Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package synapse.reader;

import org.jetbrains.annotations.NotNull;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import synapse.model.Synapse.Api;
import synapse.model.Synapse.Call;
import synapse.model.Synapse.CallEndpoint;
import synapse.model.Synapse.CallSource;
import synapse.model.Synapse.CallTarget;
import synapse.model.Synapse.ClassMediator;
import synapse.model.Synapse.Endpoint;
import synapse.model.Synapse.EndpointAuth;
import synapse.model.Synapse.EndpointAuth.BasicAuth;
import synapse.model.Synapse.EndpointAuth.OAuth;
import synapse.model.Synapse.EndpointLeaf.HttpLeaf;
import synapse.model.Synapse.EndpointTimeout;
import synapse.model.Synapse.FaultSequence;
import synapse.model.Synapse.FaultSequenceRef;
import synapse.model.Synapse.InSequence;
import synapse.model.Synapse.InboundEndpoint;
import synapse.model.Synapse.KeyStoreConfig;
import synapse.model.Synapse.OAuthGrant;
import synapse.model.Synapse.Param;
import synapse.model.Synapse.PayloadFactory;
import synapse.model.Synapse.Property;
import synapse.model.Synapse.Resource;
import synapse.model.Synapse.Respond;
import synapse.model.Synapse.Sequence;
import synapse.model.Synapse.SequenceMediator;
import synapse.model.Synapse.SynapseNode;
import synapse.model.Synapse.Unsupported;
import synapse.model.Synapse.UnsupportedArtifact;
import synapse.model.Synapse.UnsupportedPart;
import synapse.model.SynapseType;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

public class SynapseModelGenerator {

    private static final String API_TAG = "api";
    private static final String SEQUENCE_TAG = "sequence";
    private static final String DEFINITIONS_TAG = "definitions";
    private static final String RESOURCE_TAG = "resource";
    private static final String IN_SEQUENCE_TAG = "inSequence";
    private static final String FAULT_SEQUENCE_TAG = "faultSequence";
    private static final String PAYLOAD_FACTORY_TAG = "payloadFactory";
    private static final String RESPOND_TAG = "respond";
    private static final String PROPERTY_TAG = "property";
    private static final String FORMAT_TAG = "format";
    private static final String CLASS_TAG = "class";
    private static final String INBOUND_ENDPOINT_TAG = "inboundEndpoint";
    private static final String PARAMETERS_TAG = "parameters";
    private static final String PARAMETER_TAG = "parameter";
    private static final String KEYSTORE_PARAM_NAME = "keystore";
    private static final String KEY_STORE_TAG = "KeyStore";
    private static final String KEY_STORE_LOCATION_TAG = "Location";
    private static final String KEY_STORE_TYPE_TAG = "Type";
    private static final String KEY_STORE_PASSWORD_TAG = "Password";
    private static final String KEY_STORE_KEY_PASSWORD_TAG = "KeyPassword";
    private static final String HTTPS_PROTOCOL = "https";
    private static final String ENDPOINT_TAG = "endpoint";
    private static final String HTTP_TAG = "http";
    private static final String DESCRIPTION_TAG = "description";
    private static final String TIMEOUT_TAG = "timeout";
    private static final String DURATION_TAG = "duration";
    private static final String RESPONSE_ACTION_TAG = "responseAction";
    private static final String AUTHENTICATION_TAG = "authentication";
    private static final String BASIC_AUTH_TAG = "basicAuth";
    private static final String OAUTH_TAG = "oauth";
    private static final String USERNAME_TAG = "username";
    private static final String PASSWORD_TAG = "password";
    private static final String TOKEN_URL_TAG = "tokenUrl";
    private static final String CLIENT_ID_TAG = "clientId";
    private static final String CLIENT_SECRET_TAG = "clientSecret";
    private static final String REFRESH_TOKEN_TAG = "refreshToken";
    private static final String AUTH_MODE_TAG = "authMode";
    private static final String REQUEST_PARAMETERS_TAG = "requestParameters";
    private static final Map<String, OAuthGrant> OAUTH_GRANT_TAGS = Map.of(
            "clientCredentials", OAuthGrant.CLIENT_CREDENTIALS,
            "passwordCredentials", OAuthGrant.PASSWORD_CREDENTIALS,
            "authorizationCode", OAuthGrant.AUTHORIZATION_CODE);
    private static final String MONITORING_ENABLED = "enable";
    private static final List<String> ENDPOINT_KIND_ATTRIBUTES = List.of("key", "key-expression", "template");
    private static final Set<String> ENDPOINT_KINDS_BEFORE_HTTP = Set.of("address", "wsdl", "default", "loadbalance",
            "dynamicLoadbalance", "serviceDynamicLoadbalance", "failover", "recipientlist");

    private static final String CALL_TAG = "call";
    private static final String SOURCE_TAG = "source";
    private static final String TARGET_TAG = "target";
    // Read by CallMediatorFactory only for a blocking call; absent from the 4.4.0 XSD.
    private static final List<String> BLOCKING_CLIENT_ATTRIBUTES = List.of("axis2xml", "repository");

    private static final String DEFAULT_PROPERTY_SCOPE = "default";
    private static final String DEFAULT_PROPERTY_ACTION = "set";

    // Unsupported mediators whose children are themselves mediator sequences (control-flow wrappers),
    // so nested recognised mediators can still be converted. Other unsupported mediators (e.g. <log>,
    // whose <property> child is a parameter, not a context-property set) are treated as opaque leaves.
    private static final Set<String> CONTAINER_MEDIATOR_TAGS =
            Set.of("filter", "switch", "foreach", "iterate", "clone", "aggregate");

    // Child elements of a container mediator that hold a mediator sequence to descend into. Note
    // <sequence> is deliberately excluded: a keyed <sequence key="..."/> is a call mediator, while an
    // anonymous <sequence> is a container — they are told apart by their 'key' attribute at read time.
    private static final Set<String> MEDIATOR_SEQUENCE_TAGS =
            Set.of("then", "else", "case", "default", "target", "onComplete", IN_SEQUENCE_TAG);

    public static List<SynapseNode> generateModel(Element rootElement) {
        List<SynapseNode> nodes = new ArrayList<>();

        // A <definitions> root wraps several artifacts; every other root is a single artifact (a
        // supported <api>/<sequence>, or an unsupported one such as <proxy> captured for the report).
        if (DEFINITIONS_TAG.equals(rootElement.getTagName())) {
            for (Element child : childElements(rootElement)) {
                nodes.add(readArtifact(child));
            }
            return nodes;
        }

        nodes.add(readArtifact(rootElement));
        return nodes;
    }

    @NotNull
    private static SynapseNode readArtifact(Element element) {
        return switch (element.getTagName()) {
            case API_TAG -> readApi(element);
            case SEQUENCE_TAG -> readSequence(element);
            case INBOUND_ENDPOINT_TAG -> readInboundEndpoint(element);
            case ENDPOINT_TAG -> readEndpoint(element);
            default -> new UnsupportedArtifact(element.getTagName(), element.getAttribute("name"),
                    serializeElement(element));
        };
    }

    // Only an <http> leaf is converted. Synapse's EndpointFactory picks the endpoint kind from key, key-expression,
    // template and the leaves in ENDPOINT_KINDS_BEFORE_HTTP before it considers <http>, so any of those makes it a
    // different, unsupported endpoint kind.
    @NotNull
    private static SynapseNode readEndpoint(Element element) {
        List<Element> children = childElements(element);
        Optional<Element> httpElement = children.stream()
                .filter(child -> HTTP_TAG.equals(child.getTagName()))
                .findFirst();
        boolean isOtherEndpointKind = ENDPOINT_KIND_ATTRIBUTES.stream().anyMatch(element::hasAttribute)
                || children.stream().anyMatch(child -> ENDPOINT_KINDS_BEFORE_HTTP.contains(child.getTagName()));
        if (httpElement.isEmpty() || isOtherEndpointKind) {
            return new UnsupportedArtifact(element.getTagName(), element.getAttribute("name"),
                    serializeElement(element));
        }
        String name = element.getAttribute("name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Synapse endpoint must define a non-empty 'name'.");
        }
        Element http = httpElement.get();
        String uriTemplate = http.getAttribute("uri-template");
        if (uriTemplate.isBlank()) {
            throw new IllegalArgumentException("Synapse http endpoint '" + name
                    + "' must define a non-empty 'uri-template'.");
        }

        List<UnsupportedPart> unsupportedParts = new ArrayList<>();
        for (Element child : children) {
            if (!HTTP_TAG.equals(child.getTagName()) && !DESCRIPTION_TAG.equals(child.getTagName())) {
                unsupportedParts.add(unsupportedElement(child));
            }
        }
        HttpLeaf leaf = readHttpLeaf(http, uriTemplate, unsupportedParts);
        Optional<EndpointTimeout> timeout = childElements(http).stream()
                .filter(child -> TIMEOUT_TAG.equals(child.getTagName()))
                .reduce((first, last) -> last)
                .map(child -> new EndpointTimeout(childText(child, DURATION_TAG),
                        childText(child, RESPONSE_ACTION_TAG)));
        return new Endpoint(name, leaf, timeout, unsupportedParts, serializeElement(element));
    }

    // <timeout> is common to every leaf type, so readEndpoint reads it.
    @NotNull
    private static HttpLeaf readHttpLeaf(Element http, String uriTemplate, List<UnsupportedPart> unsupportedParts) {
        for (String attribute : List.of("statistics", "trace")) {
            if (MONITORING_ENABLED.equals(http.getAttribute(attribute))) {
                unsupportedParts.add(unsupportedHttpAttribute(http, attribute));
            }
        }
        // Not in the 4.4.0 XSD, but HTTPEndpointFactory honours it (HTTP/2).
        if (http.hasAttribute("version")) {
            unsupportedParts.add(unsupportedHttpAttribute(http, "version"));
        }
        Optional<EndpointAuth> auth = Optional.empty();
        for (Element child : childElements(http)) {
            if (AUTHENTICATION_TAG.equals(child.getTagName())) {
                auth = readEndpointAuth(child, unsupportedParts);
            } else if (!TIMEOUT_TAG.equals(child.getTagName())) {
                unsupportedParts.add(unsupportedElement(child));
            }
        }
        return new HttpLeaf(uriTemplate, http.getAttribute("method"), auth);
    }

    @NotNull
    private static UnsupportedPart unsupportedElement(Element element) {
        return new UnsupportedPart(element.getTagName(), "<" + element.getTagName() + ">", serializeElement(element));
    }

    @NotNull
    private static UnsupportedPart unsupportedHttpAttribute(Element http, String attribute) {
        String setting = attribute + "=\"" + http.getAttribute(attribute) + "\"";
        return new UnsupportedPart(HTTP_TAG, "<http> attribute " + setting, setting);
    }

    @NotNull
    private static Optional<EndpointAuth> readEndpointAuth(Element authentication,
                                                           List<UnsupportedPart> unsupportedParts) {
        for (Element child : childElements(authentication)) {
            switch (child.getTagName()) {
                case BASIC_AUTH_TAG -> {
                    return Optional.of(new BasicAuth(childText(child, USERNAME_TAG),
                            childText(child, PASSWORD_TAG)));
                }
                case OAUTH_TAG -> {
                    return readOAuth(child, unsupportedParts);
                }
                default -> unsupportedParts.add(unsupportedElement(child));
            }
        }
        return Optional.empty();
    }

    @NotNull
    private static Optional<EndpointAuth> readOAuth(Element oauth, List<UnsupportedPart> unsupportedParts) {
        for (Element grantElement : childElements(oauth)) {
            OAuthGrant grant = OAUTH_GRANT_TAGS.get(grantElement.getTagName());
            if (grant == null) {
                unsupportedParts.add(unsupportedElement(grantElement));
                continue;
            }
            Set<String> mappedTags = new HashSet<>(Set.of(TOKEN_URL_TAG, CLIENT_ID_TAG, CLIENT_SECRET_TAG,
                    AUTH_MODE_TAG, REQUEST_PARAMETERS_TAG));
            switch (grant) {
                case PASSWORD_CREDENTIALS -> mappedTags.addAll(Set.of(USERNAME_TAG, PASSWORD_TAG));
                case AUTHORIZATION_CODE -> mappedTags.add(REFRESH_TOKEN_TAG);
                case CLIENT_CREDENTIALS -> { }
            }
            List<Param> requestParameters = new ArrayList<>();
            for (Element field : childElements(grantElement)) {
                if (!mappedTags.contains(field.getTagName())) {
                    unsupportedParts.add(unsupportedElement(field));
                } else if (REQUEST_PARAMETERS_TAG.equals(field.getTagName())) {
                    for (Element parameter : childElements(field)) {
                        if (PARAMETER_TAG.equals(parameter.getTagName())) {
                            requestParameters.add(new Param(parameter.getAttribute("name"),
                                    parameter.getTextContent().trim()));
                        }
                    }
                }
            }
            return Optional.of(new OAuth(grant, childText(grantElement, TOKEN_URL_TAG),
                    childText(grantElement, CLIENT_ID_TAG), childText(grantElement, CLIENT_SECRET_TAG),
                    childText(grantElement, USERNAME_TAG), childText(grantElement, PASSWORD_TAG),
                    childText(grantElement, REFRESH_TOKEN_TAG), childText(grantElement, AUTH_MODE_TAG),
                    requestParameters));
        }
        return Optional.empty();
    }

    @NotNull
    private static String childText(Element parent, String tag) {
        return childElements(parent).stream()
                .filter(child -> tag.equals(child.getTagName()))
                .findFirst()
                .map(child -> child.getTextContent().trim())
                .orElse("");
    }

    @NotNull
    private static InboundEndpoint readInboundEndpoint(Element element) {
        assert element != null : "element must not be null";
        String name = element.getAttribute("name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Synapse inboundEndpoint must define a non-empty 'name'.");
        }
        String onErrorKey = element.getAttribute("onError");
        boolean isHttpsProtocol = HTTPS_PROTOCOL.equalsIgnoreCase(element.getAttribute("protocol"));

        List<Param> parameters = new ArrayList<>();
        Optional<KeyStoreConfig> keyStore = Optional.empty();
        for (Element child : childElements(element)) {
            if (PARAMETERS_TAG.equals(child.getTagName())) {
                for (Element parameter : childElements(child)) {
                    if (!PARAMETER_TAG.equals(parameter.getTagName())) {
                        continue;
                    }
                    // An https keystore parameter nests a <KeyStore> element; read as a plain Param,
                    // getTextContent() would flatten it into a whitespace blob. Gated to https only so a
                    // keystore on any other protocol still reaches reportUnsupportedParameter as before.
                    if (isHttpsProtocol && KEYSTORE_PARAM_NAME.equals(parameter.getAttribute("name"))) {
                        keyStore = readKeyStoreConfig(parameter);
                    } else {
                        parameters.add(new Param(parameter.getAttribute("name"), parameter.getTextContent().trim()));
                    }
                }
            }
        }

        return new InboundEndpoint(name, element.getAttribute("protocol"), element.getAttribute("class"),
                element.getAttribute("sequence"),
                onErrorKey.isBlank() ? new FaultSequenceRef.None() : new FaultSequenceRef.KeyRef(onErrorKey),
                parameters, keyStore, Boolean.parseBoolean(element.getAttribute("suspend")),
                serializeElement(element));
    }

    // Reads <parameter name="keystore"><KeyStore><Location/><Type/><Password/><KeyPassword/></KeyStore>
    // </parameter>; each KeyStore child is a leaf, so getTextContent() is safe on them.
    @NotNull
    private static Optional<KeyStoreConfig> readKeyStoreConfig(Element keystoreParameter) {
        for (Element keyStoreElement : childElements(keystoreParameter)) {
            if (!KEY_STORE_TAG.equals(keyStoreElement.getTagName())) {
                continue;
            }
            String location = "";
            String type = "";
            String password = "";
            Optional<String> keyPassword = Optional.empty();
            for (Element field : childElements(keyStoreElement)) {
                switch (field.getTagName()) {
                    case KEY_STORE_LOCATION_TAG -> location = field.getTextContent().trim();
                    case KEY_STORE_TYPE_TAG -> type = field.getTextContent().trim();
                    case KEY_STORE_PASSWORD_TAG -> password = field.getTextContent().trim();
                    case KEY_STORE_KEY_PASSWORD_TAG -> keyPassword = Optional.of(field.getTextContent().trim());
                    default -> { }
                }
            }
            return Optional.of(new KeyStoreConfig(location, type, password, keyPassword));
        }
        return Optional.empty();
    }

    private static Api readApi(Element element) {
        String name = element.getAttribute("name");
        String context = element.getAttribute("context");

        List<SynapseNode> resources = new ArrayList<>();
        for (Element child : childElements(element)) {
            if (RESOURCE_TAG.equals(child.getTagName())) {
                resources.add(readResource(child));
            }
        }

        return new Api(name, context, resources);
    }

    private static Resource readResource(Element element) {
        String methods = element.getAttribute("methods");
        String faultSequenceKey = element.getAttribute("faultSequence");

        String uriTemplate = element.getAttribute("uri-template");
        String urlMapping = element.getAttribute("url-mapping");
        // A resource with neither 'uri-template' nor 'url-mapping' matches any path in Synapse; it is
        // converted to a Ballerina rest path parameter rather than being rejected.
        boolean matchAnyPath = uriTemplate.isEmpty() && urlMapping.isEmpty();
        String template = !uriTemplate.isEmpty() ? uriTemplate : urlMapping;

        String path = "";
        String query = "";
        int queryStart = template.indexOf('?');
        if (queryStart >= 0) {
            path = template.substring(0, queryStart);
            query = template.substring(queryStart + 1);
        } else {
            path = template;
        }

        List<String> queryParams = new ArrayList<>();
        if (!query.isEmpty()) {
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                String key = eq >= 0 ? pair.substring(0, eq) : pair;
                if (!key.isEmpty()) {
                    queryParams.add(key);
                }
            }
        }

        // A faultSequence="X" attribute takes priority over an inline <faultSequence>, mirroring
        // Synapse's own ResourceFactory#configureSequences: once the attribute is present, the inline
        // element is never parsed into a mediator sequence at all.
        boolean hasFaultSequenceKey = !faultSequenceKey.isBlank();
        InSequence inSequence = null;
        FaultSequence faultSequence = null;
        for (Element child : childElements(element)) {
            if (IN_SEQUENCE_TAG.equals(child.getTagName()) && inSequence == null) {
                inSequence = readInSequence(child);
            } else if (!hasFaultSequenceKey && FAULT_SEQUENCE_TAG.equals(child.getTagName())
                    && faultSequence == null) {
                faultSequence = readFaultSequence(child);
            }
        }

        FaultSequenceRef faultSequenceRef = hasFaultSequenceKey ? new FaultSequenceRef.KeyRef(faultSequenceKey)
                : faultSequence != null ? new FaultSequenceRef.Inline(faultSequence) : new FaultSequenceRef.None();
        return new Resource(methods, path, matchAnyPath, queryParams, inSequence, faultSequenceRef);
    }

    private static Sequence readSequence(Element element) {
        String name = element.getAttribute("name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Synapse sequence must define a non-empty 'name'.");
        }
        String onError = element.getAttribute("onError");
        String description = element.getAttribute("description");
        return new Sequence(name, onError, description, readMediators(element));
    }

    private static InSequence readInSequence(Element element) {
        return new InSequence(readMediators(element));
    }

    private static FaultSequence readFaultSequence(Element element) {
        return new FaultSequence(readMediators(element));
    }

    private static List<SynapseNode> readMediators(Element element) {
        List<SynapseNode> mediators = new ArrayList<>();
        for (Element child : childElements(element)) {
            mediators.add(readMediator(child));
        }
        return mediators;
    }

    @NotNull
    private static SynapseNode readMediator(Element child) {
        return switch (child.getTagName()) {
            case PAYLOAD_FACTORY_TAG -> readPayloadFactory(child);
            case RESPOND_TAG -> new Respond();
            case PROPERTY_TAG -> readProperty(child);
            case SEQUENCE_TAG -> {
                String key = child.getAttribute("key");
                if (key.isBlank()) {
                    throw new IllegalArgumentException("Synapse sequence mediator must define a non-empty 'key'.");
                }
                yield new SequenceMediator(key);
            }
            case CLASS_TAG -> readClass(child);
            case CALL_TAG -> readCall(child);
            // An unsupported mediator is captured verbatim as a to-do rather than dropped. For a
            // control-flow wrapper, its nested mediator sequences are still read so supported children
            // can be converted; all other mediators are opaque leaves.
            default -> new Unsupported(child.getTagName(), serializeElement(child),
                    CONTAINER_MEDIATOR_TAGS.contains(child.getTagName())
                            ? collectNestedMediators(child) : List.of());
        };
    }

    // The runtime default is false, although the XSD says true (CallMediatorFactory).
    @NotNull
    private static Call readCall(Element element) {
        boolean blocking = Boolean.parseBoolean(element.getAttribute("blocking"));
        List<UnsupportedPart> unsupportedParts = new ArrayList<>();
        if (blocking) {
            for (String attribute : BLOCKING_CLIENT_ATTRIBUTES) {
                if (element.hasAttribute(attribute)) {
                    String setting = attribute + "=\"" + element.getAttribute(attribute) + "\"";
                    unsupportedParts.add(new UnsupportedPart(CALL_TAG, "<call> attribute " + setting, setting));
                }
            }
        }
        return new Call(readCallEndpoint(element), blocking,
                firstChild(element, SOURCE_TAG).map(SynapseModelGenerator::readCallSource),
                firstChild(element, TARGET_TAG).map(SynapseModelGenerator::readCallTarget),
                unsupportedParts, serializeElement(element));
    }

    @NotNull
    private static CallEndpoint readCallEndpoint(Element call) {
        Optional<Element> endpoint = firstChild(call, ENDPOINT_TAG);
        if (endpoint.isEmpty()) {
            return new CallEndpoint.NotConvertible("no <endpoint>");
        }
        String key = endpoint.get().getAttribute("key");
        if (!key.isBlank()) {
            return new CallEndpoint.KeyRef(key.trim());
        }
        if (endpoint.get().hasAttribute("key-expression")) {
            return new CallEndpoint.NotConvertible("an <endpoint key-expression> resolved per message");
        }
        return new CallEndpoint.NotConvertible("an inline <endpoint>");
    }

    // CallMediatorFactory rejects a property or custom source with no text and an inline source with no content.
    @NotNull
    private static CallSource readCallSource(Element source) {
        String type = requiredType(source);
        String contentType = source.getAttribute("contentType").trim();
        List<Element> children = childElements(source);
        if ("inline".equals(type) && !children.isEmpty()) {
            return new CallSource(type, serializeElement(children.get(0)), true, contentType);
        }
        String text = source.getTextContent().trim();
        if (text.isEmpty() && !"body".equals(type)) {
            throw new IllegalArgumentException("Synapse call <source type=\"" + type + "\"> must have content.");
        }
        return new CallSource(type, text, false, contentType);
    }

    @NotNull
    private static CallTarget readCallTarget(Element target) {
        String type = requiredType(target);
        String text = target.getTextContent().trim();
        if (text.isEmpty() && !"body".equals(type)) {
            throw new IllegalArgumentException("Synapse call <target type=\"" + type + "\"> must name a "
                    + type + ".");
        }
        return new CallTarget(type, text);
    }

    @NotNull
    private static String requiredType(Element element) {
        String type = element.getAttribute("type").trim();
        if (type.isEmpty()) {
            throw new IllegalArgumentException("Synapse call <" + element.getTagName()
                    + "> must define a 'type'.");
        }
        return type;
    }

    @NotNull
    private static Optional<Element> firstChild(Element parent, String tag) {
        return childElements(parent).stream().filter(child -> tag.equals(child.getTagName())).findFirst();
    }

    @NotNull
    private static List<SynapseNode> collectNestedMediators(Element wrapper) {
        List<SynapseNode> nested = new ArrayList<>();
        for (Element child : childElements(wrapper)) {
            if (isMediatorSequenceContainer(child)) {
                nested.addAll(collectNestedMediators(child));
            } else {
                nested.add(readMediator(child));
            }
        }
        return nested;
    }

    private static boolean isMediatorSequenceContainer(Element element) {
        if (MEDIATOR_SEQUENCE_TAGS.contains(element.getTagName())) {
            return true;
        }
        return SEQUENCE_TAG.equals(element.getTagName()) && element.getAttribute("key").isBlank();
    }

    @NotNull
    private static Property readProperty(Element element) {
        String name = element.getAttribute("name");

        SynapseType type = SynapseType.from(element.getAttribute("type"));

        String scope = element.getAttribute("scope");
        if (scope.isEmpty()) {
            scope = DEFAULT_PROPERTY_SCOPE;
        }

        String value = element.getAttribute("value");
        String expression = element.getAttribute("expression");

        // A property carrying its value as an inline XML child element (e.g.
        // <property ...><foo>bar</foo></property>) is an OM value regardless of the declared type;
        // capture the serialized child so the converter emits it as an xml literal.
        String omElement = "";
        if (value.isEmpty() && expression.isEmpty()) {
            List<Element> children = childElements(element);
            if (!children.isEmpty()) {
                omElement = serializeElement(children.get(0));
            }
        }

        String action = element.getAttribute("action");
        if (action.isEmpty()) {
            action = DEFAULT_PROPERTY_ACTION;
        }

        return new Property(name, type, scope, value, expression, omElement, action);
    }

    private static PayloadFactory readPayloadFactory(Element element) {
        String mediaType = element.getAttribute("media-type");
        String format = "";
        for (Element child : childElements(element)) {
            if (FORMAT_TAG.equals(child.getTagName())) {
                format = child.getTextContent().trim();
            }
        }
        return new PayloadFactory(mediaType, format);
    }

    private static String serializeElement(Element element) {
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(element), new StreamResult(writer));
            return writer.toString().trim();
        } catch (TransformerException e) {
            throw new IllegalStateException("Failed to serialize property element", e);
        }
    }

    private static List<Element> childElements(Element parent) {
        List<Element> elements = new ArrayList<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                elements.add((Element) node);
            }
        }
        return elements;
    }

    private static ClassMediator readClass(Element element) {
        String className = element.getAttribute("name");
        if (className.isBlank()) {
            throw new IllegalArgumentException("Synapse class mediator must define a non-empty 'name'.");
        }
        List<Property> properties = new ArrayList<>();
        for (Element child : childElements(element)) {
            if (PROPERTY_TAG.equals(child.getTagName())) {
                properties.add(readProperty(child));
            }
        }
        return new ClassMediator(className, properties);
    }
}
