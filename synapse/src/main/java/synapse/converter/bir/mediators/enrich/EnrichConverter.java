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
package synapse.converter.bir.mediators.enrich;

import common.BallerinaModel.Expression.XMLTemplate;
import common.BallerinaModel.Statement;
import common.ConversionUtils;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.bir.BIRConverter;
import synapse.converter.bir.mediators.enrich.EnrichPath.JsonPath;
import synapse.converter.bir.mediators.enrich.EnrichPath.XmlPath;
import synapse.converter.bir.mediators.enrich.InlineJson.Parsed;
import synapse.converter.bir.mediators.enrich.InlineJson.Placeholder;
import synapse.model.Synapse.Enrich;
import synapse.model.Synapse.EnrichInline;
import synapse.model.Synapse.EnrichSource;
import synapse.model.Synapse.EnrichTarget;
import synapse.model.Synapse.SynapseNode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts a Synapse {@code <enrich>} mediator into an assignment to {@code ctx.payload} or to the target property,
 * calling the helpers in {@link EnrichFunction} for anything beyond a plain copy.
 */
public class EnrichConverter implements BIRConverter<ScopeContext> {

    @Override
    public void convert(SynapseNode node, ScopeContext context) {
        Enrich enrich = (Enrich) node;
        context.ensureContextAvailable();
        try {
            new Conversion(enrich, context.shared()).convert().applyTo(context);
        } catch (UnsupportedEnrichException e) {
            reportUnsupported(enrich, e.getMessage(), context);
        }
    }

    private static void reportUnsupported(Enrich enrich, String detail, ScopeContext context) {
        String file = context.shared().currentFile();
        String origin = file.isEmpty() ? "" : " (from " + file + ")";
        context.statements().add(new Statement.Comment("TODO: Unsupported Synapse enrich" + origin + ". " + detail
                + "\nOriginal Synapse:\n" + enrich.rawXml()));
        context.shared().reportUnsupported(
                new UnsupportedEntry("Unsupported enrich", "enrich", file, detail, enrich.rawXml()));
    }

    // Collects the output of one enrich, so that nothing reaches the context when part of it is unsupported.
    private static final class Conversion {

        private static final String PAYLOAD = "ctx.payload";
        private static final String ANYDATA = "anydata";
        private static final String DEFAULT_SCOPE = "default";
        private static final String JSON_EVAL_PREFIX = "json-eval(";
        private static final Pattern PROPERTY_EXPRESSION = Pattern.compile(
                "\\$ctx:(?<ctx>[\\w.-]+)|get-property\\(\\s*(?:['\"]default['\"]\\s*,\\s*)?"
                        + "['\"](?<name>[^'\"]+)['\"]\\s*\\)");
        private static final Pattern HEADER_EXPRESSION = Pattern.compile("\\$trp:(?<name>[\\w.-]+)");

        private final Enrich enrich;
        private final ConversionContext shared;
        private final EnrichSource source;
        private final EnrichTarget target;
        private final List<String> statements = new ArrayList<>();
        private final Set<EnrichFunction> functions = new LinkedHashSet<>();
        private final Set<String> readProperties = new LinkedHashSet<>();
        private final Set<String> writtenProperties = new LinkedHashSet<>();
        private final Set<String> modifiedProperties = new LinkedHashSet<>();

        private Conversion(Enrich enrich, ConversionContext shared) {
            this.enrich = enrich;
            this.shared = shared;
            this.source = enrich.source();
            this.target = enrich.target();
        }

        private void applyTo(ScopeContext context) {
            functions.forEach(function -> function.register(shared));
            writtenProperties.forEach(name -> shared.addProperty(name, ANYDATA, DEFAULT_SCOPE));
            readProperties.forEach(name -> shared.addPropertyRead(name, neverSetEntry(name)));
            modifiedProperties.forEach(name -> shared.addPropertyModification(name, neverSetEntry(name)));
            statements.forEach(statement ->
                    context.statements().add(new Statement.BallerinaStatement(statement)));
        }

        @NotNull
        private UnsupportedEntry neverSetEntry(String name) {
            return new UnsupportedEntry("Property read by enrich but never set", "enrich", shared.currentFile(),
                    "The property '" + name + "' is not set by any converted mediator, so it has no value in the "
                            + "generated code.", enrich.rawXml());
        }

        @NotNull
        private Conversion convert() {
            rejectInvalidCombination();
            if (target.action().equals("remove")) {
                convertRemove();
                return this;
            }
            switch (target.type()) {
                case "body" -> convertBodyTarget();
                case "envelope" -> convertEnvelopeTarget();
                case "property" -> convertPropertyTarget(requiredProperty(target.property()));
                case "key" -> convertKeyTarget();
                case "custom" -> convertCustomTarget();
                case "variable" -> throw unsupported("The 'variable' target is not supported.");
                default -> throw unsupported("MI does not accept the target type '" + target.type() + "'.");
            }
            return this;
        }

        // The combinations MI's EnrichMediatorFactory rejects at deployment.
        private void rejectInvalidCombination() {
            String from = source.type();
            String to = target.type();
            String action = target.action();
            if (!Set.of("custom", "envelope", "body", "property", "inline").contains(from)) {
                throw unsupported("MI does not accept the source type '" + from + "'.");
            }
            if (!Set.of("replace", "child", "sibling", "remove").contains(action)) {
                throw unsupported("MI does not accept the target action '" + action + "'.");
            }
            boolean invalidTypes = switch (from) {
                case "envelope" -> Set.of("custom", "envelope", "body").contains(to);
                case "body" -> Set.of("envelope", "body", "key").contains(to);
                case "custom" -> to.equals("envelope");
                default -> false;
            };
            if (invalidTypes) {
                throw unsupported("MI does not accept the source type '" + from + "' with the target type '" + to
                        + "'.");
            }
            boolean replaceOnly = to.equals("envelope") || to.equals("key");
            boolean invalidRemove = action.equals("remove") && (!from.equals("custom")
                    || !Set.of("body", "property").contains(to));
            if (invalidRemove || (replaceOnly && !action.equals("replace"))) {
                throw unsupported("MI does not accept the '" + action + "' action with the source type '" + from
                        + "' and the target type '" + to + "'.");
            }
        }

        private void convertRemove() {
            List<JsonPath> paths = new ArrayList<>();
            String expression = jsonEvalBody(source.xpath()).orElseThrow(() ->
                    unsupported("The 'remove' action needs a json-eval(...) source."));
            for (String part : expression.split(",")) {
                JsonPath path = parsedJsonPath(part);
                if (path.steps().isEmpty()) {
                    throw unsupported("Removing the whole payload is not supported.");
                }
                paths.add(path);
            }
            if (target.type().equals("body")) {
                assign(PAYLOAD, removeAll(PAYLOAD, paths));
                return;
            }
            String name = requiredProperty(target.property());
            modifiedProperties.add(ConversionUtils.convertToBalIdentifier(name));
            String field = propertyField(name);
            assign(field, removeAll(checked(EnrichFunction.PARSE_PROPERTY, field), paths));
        }

        // Nested calls, so that a missing path leaves the original untouched as in MI.
        @NotNull
        private String removeAll(String content, List<JsonPath> paths) {
            String result = content;
            for (JsonPath path : paths) {
                result = checked(EnrichFunction.REMOVE_JSON, result, path.toBallerina());
            }
            return result;
        }

        private void convertBodyTarget() {
            if (target.action().equals("child") && isXmlSource()) {
                assign(PAYLOAD, checked(EnrichFunction.ADD_XML_CHILD, remainingXmlPayload(), "[\"*\"]", xmlValue()));
                return;
            }
            if (!target.action().equals("replace")) {
                throw unsupported("A body target only supports the 'replace' action, or 'child' with an XML source.");
            }
            if (source.inline() instanceof EnrichInline.Xml && source.type().equals("inline")) {
                assign(PAYLOAD, xmlValue());
            } else if (source.type().equals("inline") && inlineJson().kind() == InlineJson.Kind.STRUCTURE) {
                assign(PAYLOAD, inlineJson().expression());
            } else if (isJsonEvalSource()) {
                assign(PAYLOAD, call(EnrichFunction.BODY_FROM_JSON, remainingJsonPayload(),
                        checked(EnrichFunction.READ_JSON, PAYLOAD, sourceJsonPath().toBallerina())));
            } else if (source.type().equals("inline")) {
                Parsed json = inlineJson();
                assign(PAYLOAD, checked(EnrichFunction.BODY_FROM_PROPERTY, PAYLOAD,
                        json.kind() == InlineJson.Kind.DYNAMIC ? json.expression() : inlineText()));
            } else {
                assign(PAYLOAD, checked(EnrichFunction.BODY_FROM_PROPERTY, PAYLOAD, propertyValue()));
            }
        }

        // Context has no envelope, so an envelope is converted as its payload.
        private void convertEnvelopeTarget() {
            if (source.type().equals("property")) {
                assign(PAYLOAD, checked(EnrichFunction.BODY_FROM_PROPERTY, PAYLOAD, propertyValue()));
                return;
            }
            if (!(source.inline() instanceof EnrichInline.Envelope envelope)) {
                throw unsupported("An 'envelope' target needs a SOAP envelope as its source.");
            }
            if (envelope.hasHeader()) {
                throw unsupported("SOAP headers are not supported in an inline envelope.");
            }
            assign(PAYLOAD, xmlLiteral(envelope.bodyXml().orElseThrow(() ->
                    unsupported("An inline envelope with an empty SOAP body is not supported."))));
        }

        private void convertPropertyTarget(String name) {
            (target.action().equals("child") ? modifiedProperties : writtenProperties)
                    .add(ConversionUtils.convertToBalIdentifier(name));
            String field = propertyField(name);
            String value = source.type().equals("property")
                    ? checked(EnrichFunction.COPY_PROPERTY, PAYLOAD, propertyValue()) : propertyValue();
            switch (target.action()) {
                case "replace" -> assign(field, value);
                case "child" -> assign(field, checked(EnrichFunction.ADD_PROPERTY_CHILD, field,
                        isJsonEvalSource() ? sourceAsJsonText() : value));
                default -> throw unsupported("The '" + target.action()
                        + "' action is not supported for a property target.");
            }
            if (isJsonMove()) {
                assign(PAYLOAD, remainingJsonPayload());
            } else if (isXmlMove() && target.action().equals("child")) {
                assign(PAYLOAD, remainingXmlPayload());
            }
        }

        // As text, a JSON null stays distinct from a property that is not set.
        @NotNull
        private String sourceAsJsonText() {
            return "(" + checked(EnrichFunction.READ_JSON, PAYLOAD, sourceJsonPath().toBallerina())
                    + ").toJsonString()";
        }

        private void convertKeyTarget() {
            JsonPath path = parsedJsonPath(jsonEvalBody(target.xpath()).orElseThrow(() ->
                    unsupported("A 'key' target needs a json-eval(...) path.")));
            if (path.steps().isEmpty() || !(path.last() instanceof String key) || key.equals(EnrichPath.WILDCARD)) {
                throw unsupported("The path of a 'key' target must end with the key to rename.");
            }
            assign(PAYLOAD, checked(EnrichFunction.RENAME_JSON_KEY, remainingJsonPayload(), path.parent().toBallerina(),
                    BallerinaText.quote(key), jsonValue()));
        }

        private void convertCustomTarget() {
            Optional<String> jsonEval = jsonEvalBody(target.xpath());
            if (jsonEval.isPresent()) {
                convertJsonTarget(parsedJsonPath(jsonEval.get()));
                return;
            }
            Matcher property = PROPERTY_EXPRESSION.matcher(target.xpath());
            if (property.matches()) {
                convertPropertyExpressionTarget(property);
                return;
            }
            convertXmlTarget(EnrichPath.parseXml(target.xpath(), target.namespaces()).orElseThrow(() ->
                    unsupportedPath(target.xpath())));
        }

        private void convertJsonTarget(JsonPath path) {
            String value = jsonValue();
            String payload = remainingJsonPayload();
            switch (target.action()) {
                case "replace" -> {
                    if (path.steps().isEmpty() || path.last().equals(EnrichPath.WILDCARD)) {
                        throw unsupported("Replacing '" + target.xpath() + "' is not supported.");
                    }
                    assign(PAYLOAD, checked(EnrichFunction.SET_JSON, payload, path.toBallerina(), value));
                }
                case "child" -> {
                    if (path.hasWildcard()) {
                        throw unsupported("Adding a child through a wildcard path is not supported.");
                    }
                    assign(PAYLOAD, checked(EnrichFunction.ADD_JSON_CHILD, payload, path.toBallerina(), value));
                }
                default -> throw unsupported("MI does not support the 'sibling' action on JSON; use 'child'.");
            }
        }

        private void convertPropertyExpressionTarget(Matcher property) {
            if (!isXmlSource()) {
                throw unsupported("A property expression as the target is only supported with an XML source.");
            }
            if (property.group("ctx") != null && !target.action().equals("child")) {
                throw unsupported("Only the 'child' action is supported for a $ctx target.");
            }
            convertPropertyTarget(propertyName(property));
        }

        private void convertXmlTarget(XmlPath path) {
            String value = xmlValue();
            String payload = remainingXmlPayload();
            String steps = path.toBallerina();
            // MI ignores the action when the target is a text node or an attribute.
            assign(PAYLOAD, switch (path.leaf()) {
                case TEXT -> checked(EnrichFunction.SET_XML_TEXT, payload, steps, value);
                case ATTRIBUTE -> {
                    if (isXmlSource()) {
                        throw unsupported("An attribute can only be set from text.");
                    }
                    yield checked(EnrichFunction.SET_XML_ATTRIBUTE, payload, steps,
                            BallerinaText.quote(path.attribute()), value);
                }
                case ELEMENT -> checked(switch (target.action()) {
                    case "child" -> EnrichFunction.ADD_XML_CHILD;
                    case "sibling" -> EnrichFunction.ADD_XML_SIBLING;
                    default -> EnrichFunction.SET_XML;
                }, payload, steps, value);
            });
        }

        // The source as MI would store it in a property.
        @NotNull
        private String propertyValue() {
            return switch (source.type()) {
                case "body", "envelope" -> PAYLOAD;
                case "property" -> readField(requiredProperty(source.property()));
                case "inline" -> inlinePropertyValue();
                default -> isJsonEvalSource()
                        ? call(EnrichFunction.JSON_TO_PROPERTY, PAYLOAD,
                                checked(EnrichFunction.READ_JSON, PAYLOAD, sourceJsonPath().toBallerina()))
                        : xpathValue();
            };
        }

        @NotNull
        private String inlinePropertyValue() {
            if (source.inline() instanceof EnrichInline.Xml(String xml)) {
                return xmlLiteral(xml);
            }
            Parsed json = inlineJson();
            return switch (json.kind()) {
                case STRUCTURE, OTHER -> json.expression();
                case PLAIN_TEXT -> inlineText();
                // A quoted string is stored with its quotes whatever the payload is.
                case STRING -> inlineText().startsWith("\"\\\"") ? inlineText()
                        : call(EnrichFunction.JSON_TO_PROPERTY, PAYLOAD, json.expression());
                case DYNAMIC -> call(EnrichFunction.JSON_TO_PROPERTY, PAYLOAD, json.expression());
            };
        }

        @NotNull
        private String inlineText() {
            return BallerinaText.quote(((EnrichInline.Text) source.inline()).text());
        }

        // The source as a JSON value, for a json-eval or key target.
        @NotNull
        private String jsonValue() {
            return switch (source.type()) {
                case "body" -> PAYLOAD;
                case "property" -> checked(EnrichFunction.PARSE_PROPERTY,
                        readField(requiredProperty(source.property())));
                case "inline" -> {
                    Parsed json = inlineJson();
                    if (json.kind() == InlineJson.Kind.PLAIN_TEXT) {
                        throw unsupported("MI needs quotes around inline text that contains spaces or punctuation.");
                    }
                    yield json.expression();
                }
                default -> {
                    if (!isJsonEvalSource()) {
                        throw unsupported("A JSON target needs a JSON source.");
                    }
                    yield checked(EnrichFunction.READ_JSON, PAYLOAD, sourceJsonPath().toBallerina());
                }
            };
        }

        // The source as XML or text, for an XPath target.
        @NotNull
        private String xmlValue() {
            return switch (source.type()) {
                case "body" -> PAYLOAD;
                case "property" -> readField(requiredProperty(source.property()));
                case "inline" -> inlineXmlValue();
                default -> {
                    if (isJsonEvalSource()) {
                        throw unsupported("An XML target needs an XML source.");
                    }
                    yield xpathValue();
                }
            };
        }

        @NotNull
        private String inlineXmlValue() {
            if (source.inline() instanceof EnrichInline.Xml(String xml)) {
                return xmlLiteral(xml);
            }
            InlineJson.Kind kind = inlineJson().kind();
            if (kind == InlineJson.Kind.STRUCTURE || kind == InlineJson.Kind.DYNAMIC) {
                throw unsupported("JSON or an expression cannot be put into an XML target.");
            }
            return inlineText();
        }

        @NotNull
        private String xpathValue() {
            Matcher property = PROPERTY_EXPRESSION.matcher(source.xpath());
            if (property.matches()) {
                return readField(propertyName(property));
            }
            Matcher header = HEADER_EXPRESSION.matcher(source.xpath());
            if (header.matches()) {
                return headerField(header);
            }
            XmlPath path = sourceXmlPath();
            return switch (path.leaf()) {
                // MI joins all matching texts in a property; in an element, each one replaces the previous.
                case ELEMENT -> checked(EnrichFunction.SELECT_XML, PAYLOAD, path.toBallerina());
                case TEXT -> checked(EnrichFunction.SELECT_XML_TEXT, PAYLOAD, path.toBallerina(),
                        String.valueOf(target.type().equals("property")));
                case ATTRIBUTE -> throw unsupported("MI ignores an attribute used as the source.");
            };
        }

        private boolean isXmlSource() {
            if (source.type().equals("inline")) {
                return source.inline() instanceof EnrichInline.Xml;
            }
            return source.type().equals("custom") && EnrichPath.parseXml(source.xpath(), source.namespaces())
                    .filter(path -> path.leaf() == XmlPath.Leaf.ELEMENT).isPresent();
        }

        private boolean isJsonEvalSource() {
            return source.type().equals("custom") && jsonEvalBody(source.xpath()).isPresent();
        }

        private boolean isJsonMove() {
            return !source.cloned() && isJsonEvalSource();
        }

        private boolean isXmlMove() {
            return !source.cloned() && source.type().equals("custom") && isXmlSource();
        }

        // The payload once a source with clone="false" has been taken out of it.
        @NotNull
        private String remainingXmlPayload() {
            return isXmlMove() ? checked(EnrichFunction.REMOVE_XML, PAYLOAD, sourceXmlPath().toBallerina()) : PAYLOAD;
        }

        @NotNull
        private String remainingJsonPayload() {
            if (!isJsonMove()) {
                return PAYLOAD;
            }
            JsonPath path = sourceJsonPath();
            if (path.steps().isEmpty()) {
                throw unsupported("Moving the whole payload is not supported.");
            }
            return checked(EnrichFunction.REMOVE_JSON, PAYLOAD, path.toBallerina());
        }

        @NotNull
        private Parsed inlineJson() {
            if (!source.key().isEmpty() && source.inline() instanceof EnrichInline.None) {
                throw unsupported("An inline source read from a local entry or registry key is not supported.");
            }
            if (!(source.inline() instanceof EnrichInline.Text(String text))) {
                throw unsupported("This inline source cannot be used with a '" + target.type() + "' target.");
            }
            return InlineJson.parse(text, this::placeholder).orElseThrow(() -> unsupported(
                    "The inline source is not strict JSON, or uses an expression or a number that is not supported."));
        }

        @NotNull
        private Optional<Placeholder> placeholder(String expression) {
            Optional<JsonPath> path = jsonEvalBody(expression).flatMap(EnrichPath::parseJson);
            if (path.isPresent()) {
                String value = checked(EnrichFunction.INLINE_JSON_VALUE, PAYLOAD, path.get().toBallerina());
                return Optional.of(new Placeholder(value, "(" + value + ").toString()"));
            }
            Matcher property = PROPERTY_EXPRESSION.matcher(expression);
            Matcher header = HEADER_EXPRESSION.matcher(expression);
            String field;
            if (property.matches()) {
                field = readField(propertyName(property));
            } else if (header.matches()) {
                field = headerField(header);
            } else {
                return Optional.empty();
            }
            String valueOrEmpty = field + " ?: \"\"";
            return Optional.of(new Placeholder(checked(EnrichFunction.PARSE_PROPERTY, valueOrEmpty),
                    "(" + valueOrEmpty + ").toString()"));
        }

        @NotNull
        private static String xmlLiteral(String xml) {
            if (InlineJson.containsExpression(xml)) {
                throw unsupported("Expressions inside inline XML are not supported.");
            }
            if (xml.contains("`") || xml.contains("${")) {
                throw unsupported("The inline XML contains characters an xml template cannot hold.");
            }
            return new XMLTemplate(xml).toString();
        }

        @NotNull
        private JsonPath sourceJsonPath() {
            return parsedJsonPath(jsonEvalBody(source.xpath()).orElseThrow(() -> unsupportedPath(source.xpath())));
        }

        @NotNull
        private XmlPath sourceXmlPath() {
            return EnrichPath.parseXml(source.xpath(), source.namespaces())
                    .orElseThrow(() -> unsupportedPath(source.xpath()));
        }

        @NotNull
        private static JsonPath parsedJsonPath(String path) {
            return EnrichPath.parseJson(path).orElseThrow(() -> unsupportedPath(path));
        }

        @NotNull
        private static Optional<String> jsonEvalBody(String expression) {
            return expression.startsWith(JSON_EVAL_PREFIX) && expression.endsWith(")")
                    ? Optional.of(expression.substring(JSON_EVAL_PREFIX.length(), expression.length() - 1))
                    : Optional.empty();
        }

        @NotNull
        private static String requiredProperty(String name) {
            if (name.isBlank()) {
                throw unsupported("MI needs a 'property' name on a 'property' source or target.");
            }
            return name;
        }

        @NotNull
        private static String propertyName(Matcher property) {
            return property.group("ctx") != null ? property.group("ctx") : property.group("name");
        }

        @NotNull
        private String readField(String name) {
            readProperties.add(ConversionUtils.convertToBalIdentifier(name));
            return propertyField(name);
        }

        @NotNull
        private static String propertyField(String name) {
            return "ctx.variables." + ConversionUtils.convertToBalIdentifier(name);
        }

        @NotNull
        private static String headerField(Matcher header) {
            return "ctx.headers[" + BallerinaText.quote(header.group("name")) + "]";
        }

        @NotNull
        private String call(EnrichFunction function, String... arguments) {
            functions.add(function);
            return function.call(shared, arguments);
        }

        @NotNull
        private String checked(EnrichFunction function, String... arguments) {
            return "check " + call(function, arguments);
        }

        private void assign(String assignee, String value) {
            statements.add(assignee + " = " + value + ";");
        }

        @NotNull
        private static UnsupportedEnrichException unsupportedPath(String path) {
            return unsupported("The path '" + path + "' is not supported.");
        }

        @NotNull
        private static UnsupportedEnrichException unsupported(String detail) {
            return new UnsupportedEnrichException(detail);
        }
    }

    private static final class UnsupportedEnrichException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private UnsupportedEnrichException(String detail) {
            super(detail);
        }
    }
}
