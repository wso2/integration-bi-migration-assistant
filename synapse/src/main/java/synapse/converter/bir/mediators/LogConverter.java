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
package synapse.converter.bir.mediators;

import common.BallerinaModel.Expression.StringTemplate;
import common.BallerinaModel.Expression.XMLTemplate;
import common.BallerinaModel.Import;
import common.BallerinaModel.Statement;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.TypeConverter;
import synapse.converter.bir.BIRConverter;
import synapse.model.Synapse;
import synapse.model.Synapse.Log;
import synapse.model.Synapse.Property;
import synapse.model.Synapse.SynapseNode;
import synapse.model.SynapseType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Converts a {@code <log>} mediator to a {@code log:print*} call. {@code category} picks the function
 * ({@code TRACE} becomes {@code printDebug}, {@code FATAL} becomes {@code printError}); {@code level} picks
 * the content. Only {@code custom} is exact: the built-in fields of the other levels have no
 * {@code Context} equivalent and are reported for manual conversion.
 */
public class LogConverter implements BIRConverter<ScopeContext> {

    private static final Import LOG_IMPORT = new Import("ballerina", "log");

    private static final String CUSTOM_LEVEL = "custom";
    private static final String HEADERS_LEVEL = "headers";
    private static final String FULL_LEVEL = "full";
    private static final Set<String> KNOWN_LEVELS = Set.of("simple", HEADERS_LEVEL, FULL_LEVEL, CUSTOM_LEVEL);
    private static final Set<String> KNOWN_CATEGORIES = Set.of("INFO", "TRACE", "DEBUG", "WARN", "ERROR", "FATAL");

    @Override
    public void convert(SynapseNode node, ScopeContext context) {
        Log log = (Log) node;
        String level = normalize("level", log.level(), KNOWN_LEVELS, Synapse.DEFAULT_LOG_LEVEL, context);
        log.unrecognizedChildren().forEach(child -> reportUnrecognizedChild(child, context));

        String separator = StringTemplate.escapeText(log.separator());
        PropertiesResult properties = propertiesBody(log, separator, context);
        if (FULL_LEVEL.equals(level) || properties.needsContext()) {
            context.ensureContextAvailable();
        }

        String body = properties.body();
        if (FULL_LEVEL.equals(level)) {
            // ${...} needs a basic type, and ctx.payload is anydata.
            String payloadEntry = "Payload: ${"
                    + TypeConverter.convertAnyData("ctx.payload", SynapseType.STRING, context.shared()) + "}";
            body = body.isEmpty() ? payloadEntry : body + separator + payloadEntry;
        }
        if (!CUSTOM_LEVEL.equals(level)) {
            reportUnreplicatedBuiltinFields(log, level, context);
        }

        context.importStatements().add(LOG_IMPORT);
        context.statements().add(new Statement.BallerinaStatement(
                "log:" + logFunctionFor(normalize("category", log.category(), KNOWN_CATEGORIES,
                        Synapse.DEFAULT_LOG_CATEGORY, context)) + "(" + new StringTemplate(body) + ");"));
    }

    // needsContext: whether any property value references ctx.
    private record PropertiesResult(String body, boolean needsContext) {
    }

    private static PropertiesResult propertiesBody(Log log, String escapedSeparator, ScopeContext context) {
        List<String> parts = new ArrayList<>();
        boolean needsContext = false;
        for (Property property : log.properties()) {
            String name = StringTemplate.escapeText(property.name());
            if (property.hasOmElement()) {
                String xmlLiteral = new XMLTemplate(StringTemplate.escapeText(property.omElement())).toString();
                parts.add(name + " = ${"
                        + TypeConverter.convertAnyData(xmlLiteral, SynapseType.STRING, context.shared()) + "}");
                continue;
            }
            // Synapse logs a static value verbatim, so it goes in as template text.
            if (!property.hasExpression()) {
                parts.add(name + " = " + StringTemplate.escapeText(property.value()));
                continue;
            }
            Optional<String> value =
                    PropertyConverter.resolveExpression(property.expression(), false, SynapseType.STRING, context);
            if (value.isEmpty()) {
                reportUnconvertedProperty(property, context);
                continue;
            }
            needsContext = true;
            parts.add(name + " = ${" + value.get() + "}");
        }
        return new PropertiesResult(String.join(escapedSeparator, parts), needsContext);
    }

    // resolveExpression already emitted the inline comment.
    private static void reportUnconvertedProperty(Property property, ScopeContext context) {
        String detail = "The expression of log property '" + property.name() + "' could not be converted; the "
                + "property is omitted from the logged message. Manual conversion required.";
        context.shared().reportUnsupported(new UnsupportedEntry("Unsupported log property", "log",
                context.shared().currentFile(), detail,
                "<property name=\"" + property.name() + "\" expression=\"" + property.expression() + "\"/>"));
    }

    private static String logFunctionFor(String category) {
        return switch (category) {
            case "DEBUG", "TRACE" -> "printDebug";
            case "WARN" -> "printWarn";
            case "ERROR", "FATAL" -> "printError";
            default -> "printInfo";
        };
    }

    private static String normalize(String attribute, String value, Set<String> known, String fallback,
                                     ScopeContext context) {
        if (known.contains(value)) {
            return value;
        }
        String file = context.shared().currentFile();
        String detail = "Unrecognized log " + attribute + " '" + value + "'; falling back to '" + fallback + "'.";
        context.statements().add(new Statement.Comment("TODO: " + detail));
        context.shared().reportUnsupported(
                new UnsupportedEntry("Unsupported log attribute", "log", file, detail,
                        "<log " + attribute + "=\"" + value + "\">"));
        return fallback;
    }

    // Synapse allows only <property> under <log>.
    private static void reportUnrecognizedChild(String rawXml, ScopeContext context) {
        String file = context.shared().currentFile();
        String detail = "A <log> child other than <property> is not supported; manual conversion required.";
        context.statements().add(new Statement.Comment("TODO: " + detail + "\nOriginal Synapse:\n" + rawXml));
        context.shared().reportUnsupported(
                new UnsupportedEntry("Unsupported log child", "log", file, detail, rawXml));
    }

    // Per Synapse's LogMediator, 'headers' adds only correlation_id and the SOAP headers.
    private static String missingBuiltinFields(String level) {
        return HEADERS_LEVEL.equals(level)
                ? "correlation_id and the SOAP header blocks"
                : "To/From/WSAction/SOAPAction/ReplyTo/MessageID, and correlation_id";
    }

    private static void reportUnreplicatedBuiltinFields(Log log, String level, ScopeContext context) {
        String file = context.shared().currentFile();
        String fallbackNote = level.equals(log.level()) ? "" : " ('" + log.level() + "' is not a log level, so "
                + "'" + level + "' is used)";
        String detail = "Synapse's '" + level + "' log level" + fallbackNote + " also logs built-in fields ("
                + missingBuiltinFields(level) + ") that have no equivalent in the generated Context; only the "
                + "listed <property> values" + (FULL_LEVEL.equals(level) ? " and the current payload are" : " are")
                + " logged. Manual conversion required for full parity.";
        context.statements().add(new Statement.Comment("TODO: " + detail));
        context.shared().reportUnsupported(
                new UnsupportedEntry("Partially supported log level", "log", file, detail,
                        "<log level=\"" + log.level() + "\">"));
    }
}
