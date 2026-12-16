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

import common.BallerinaModel.Expression.BallerinaExpression;
import common.BallerinaModel.Expression.StringTemplate;
import common.BallerinaModel.Expression.XMLTemplate;
import common.BallerinaModel.Function;
import common.BallerinaModel.Parameter;
import common.BallerinaModel.Statement;
import common.BallerinaModel.Statement.BallerinaStatement;
import common.BallerinaModel.TypeDesc.BallerinaType;
import common.BallerinaModel.TypeDesc.BuiltinType;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext;
import synapse.converter.ConversionContext.HttpEndpointClient;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.TypeConverter;
import synapse.converter.bir.BIRConverter;
import synapse.model.DependencyGraph.UnsupportedArtifactEntry;
import synapse.model.Synapse.Call;
import synapse.model.Synapse.CallEndpoint;
import synapse.model.Synapse.CallSource;
import synapse.model.Synapse.CallTarget;
import synapse.model.Synapse.Kind;
import synapse.model.Synapse.SynapseNode;
import synapse.model.Synapse.UnsupportedPart;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts {@code <call>} into a {@link #CALL_FUNCTION} call on the endpoint's {@code http:Client}.
 */
public class CallConverter implements BIRConverter<ScopeContext> {

    public static final String CALL_FUNCTION = "callEndpoint";
    public static final String REST_URL_POSTFIX_FUNCTION = "withRestUrlPostfix";
    private static final String UNSUPPORTED_CATEGORY = "Unsupported call configuration";
    private static final String APPROXIMATED_CATEGORY = "Approximated call configuration";
    private static final String UNRESOLVED_CATEGORY = "Unresolved endpoint";
    private static final String CALL_TAG = "call";
    private static final String BODY = "body";
    private static final String PROPERTY = "property";
    private static final String INLINE = "inline";
    private static final String FALLBACK_METHOD = "GET";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)}");
    private static final Pattern URI_VAR = Pattern.compile("uri\\.var\\.(\\w+)");
    private static final Pattern QUERY_PARAM = Pattern.compile("query\\.param\\.(\\w+)");
    // RFC 6570 operators and modifiers; Synapse's URITemplate supports them, the converter only simple expansion.
    private static final Pattern EXPANSION_OPERATOR = Pattern.compile("^[+#./;?&]|[,*:]");

    @Override
    public void convert(SynapseNode node, ScopeContext context) {
        Call call = (Call) node;
        context.ensureContextAvailable();
        for (UnsupportedPart part : call.unsupportedParts()) {
            reportWithComment(context, UNSUPPORTED_CATEGORY, "The " + part.description()
                    + " configures a custom Axis2 client, which has no http:Client equivalent; it is ignored.",
                    call.rawXml());
        }
        if (!(call.endpoint() instanceof CallEndpoint.KeyRef(String key))) {
            reportWithComment(context, UNSUPPORTED_CATEGORY, "A <call> with "
                    + ((CallEndpoint.NotConvertible) call.endpoint()).description()
                    + " is not converted; manual conversion required.", call.rawXml());
            return;
        }
        Optional<HttpEndpointClient> client = context.shared().httpEndpointClient(key);
        if (client.isEmpty()) {
            reportMissingClient(key, call, context);
            return;
        }

        List<String> unsupported = new ArrayList<>();
        Optional<String> payload = payloadExpression(call.source(), context, unsupported);
        Optional<String> assignee = assignee(call.target(), unsupported);
        Optional<String> path = unsupported.isEmpty()
                ? pathExpression(client.get().pathTemplate(), key, call, context, unsupported) : Optional.empty();
        if (!unsupported.isEmpty()) {
            for (String detail : unsupported) {
                reportWithComment(context, UNSUPPORTED_CATEGORY, detail, call.rawXml());
            }
            return;
        }
        call.target().filter(target -> PROPERTY.equals(target.type())).ifPresent(target -> {
            context.shared().addProperty(target.value(), BuiltinType.ANYDATA.toString(), "default");
            report(context, APPROXIMATED_CATEGORY, "The response of the call to endpoint '" + key
                    + "' is stored in property '" + target.value() + "' as a json, xml, string or byte[] value "
                    + "rather than Synapse's OM/JSON message, so string conversions of it may differ.",
                    call.rawXml());
        });

        List<String> args = new ArrayList<>(List.of("ctx", client.get().clientVar(),
                TypeConverter.stringLiteral(httpMethod(client.get(), key, call, context)).toString(),
                withRestUrlPostfix(path.orElseThrow(), call, client.get(), context), payload.orElseThrow(),
                String.valueOf(!call.blocking() && keepsResponseAsMessage(call)),
                String.valueOf(call.blocking())));
        call.source().map(CallSource::contentType).filter(contentType -> !contentType.isEmpty())
                .ifPresent(contentType -> args.add(TypeConverter.stringLiteral(contentType).toString()));
        context.shared().addConverterFunction(callEndpointFunction());
        String result = "check " + CALL_FUNCTION + "(" + String.join(", ", args) + ")";
        if (hasPropertyTarget(call) && keepsResponseAsMessage(call)) {
            context.statements().add(new BallerinaStatement("ctx.payload = " + result + ";"));
            context.statements().add(new BallerinaStatement(assignee.orElseThrow() + " = ctx.payload;"));
            return;
        }
        context.statements().add(new BallerinaStatement(assignee.orElseThrow() + " = " + result + ";"));
    }

    // MI treats a body source as no source, so a property target doesn't restore the original message.
    private static boolean keepsResponseAsMessage(Call call) {
        return !hasPropertyTarget(call) || call.source().map(CallSource::type).map(BODY::equals).orElse(false);
    }

    private static boolean hasPropertyTarget(Call call) {
        return call.target().map(CallTarget::type).map(PROPERTY::equals).orElse(false);
    }

    // MI appends REST_URL_POSTFIX unless a non-blocking call targets an HTTP endpoint with a method.
    @NotNull
    private static String withRestUrlPostfix(String path, Call call, HttpEndpointClient client,
                                             ScopeContext context) {
        if (!call.blocking() && !client.method().isEmpty()) {
            return path;
        }
        context.shared().addConverterFunction(restUrlPostfixFunction());
        return REST_URL_POSTFIX_FUNCTION + "(" + path + ", ctx." + ConversionContext.REST_URL_POSTFIX_FIELD + ")";
    }

    // Joins like BlockingMsgSenderUtils#getEPRWithRestURLPostfix.
    @NotNull
    private static Function restUrlPostfixFunction() {
        return new Function(REST_URL_POSTFIX_FUNCTION, List.of(
                new Parameter("path", BuiltinType.STRING),
                new Parameter("postfix", BuiltinType.STRING)),
                BuiltinType.STRING,
                List.<Statement>of(
                        new BallerinaStatement("if postfix == \"\" { return path; }"),
                        new BallerinaStatement("if path.endsWith(\"/\") && postfix.startsWith(\"/\") {"
                                + " return path + postfix.substring(1); }"),
                        new BallerinaStatement("if path.endsWith(\"/\") && postfix.startsWith(\"?\") {"
                                + " return path.substring(0, path.length() - 1) + postfix; }"),
                        new BallerinaStatement("if !path.endsWith(\"/\") && !postfix.startsWith(\"/\")"
                                + " && !postfix.startsWith(\"?\") { return path + \"/\" + postfix; }"),
                        new BallerinaStatement("return path + postfix;")));
    }

    // A known but unconverted endpoint is reported; an unknown key fails at runtime, as in MI.
    private static void reportMissingClient(String key, Call call, ScopeContext context) {
        if (context.shared().dependencyGraph().nodes().keySet().stream()
                .anyMatch(artifact -> artifact.kind() == Kind.ENDPOINT && artifact.name().equals(key))
                || context.shared().dependencyGraph().unsupportedArtifacts().stream()
                .map(UnsupportedArtifactEntry::name).anyMatch(key::equals)) {
            reportWithComment(context, UNSUPPORTED_CATEGORY, "Endpoint '" + key + "' was not converted to an "
                    + "http:Client (see its own report entry), so this <call> is not converted; manual conversion "
                    + "required.", call.rawXml());
            return;
        }
        reportWithComment(context, UNRESOLVED_CATEGORY, "Endpoint '" + key + "' is not defined in the project; "
                + "manual conversion required.", call.rawXml());
        context.statements().add(new BallerinaStatement("fail error(" + TypeConverter.stringLiteral(
                "Unresolved endpoint reference: '" + key + "'") + ");"));
        context.setTerminated(true);
    }

    // Synapse reuses the incoming request's method when the endpoint sets none (HTTPEndpoint#processHttpMethod).
    @NotNull
    private static String httpMethod(HttpEndpointClient client, String key, Call call, ScopeContext context) {
        if (!client.method().isEmpty()) {
            return client.method();
        }
        if (!context.requestMethod().isEmpty()) {
            return context.requestMethod();
        }
        reportWithComment(context, APPROXIMATED_CATEGORY, "Endpoint '" + key + "' has no method, so Synapse reuses "
                + "the incoming request's method, which is not known here; " + FALLBACK_METHOD + " is used.",
                call.rawXml());
        return FALLBACK_METHOD;
    }

    // Undefined placeholders expand to "", or stay as written when no uri.var/query.param property exists.
    @NotNull
    private static Optional<String> pathExpression(String pathTemplate, String key, Call call, ScopeContext context,
                                                   List<String> unsupported) {
        StringBuilder template = new StringBuilder();
        StringBuilder plainPath = new StringBuilder();
        boolean interpolates = false;
        int staticStart = 0;
        Matcher placeholder = PLACEHOLDER.matcher(pathTemplate);
        while (placeholder.find()) {
            template.append(escapeTemplateText(pathTemplate.substring(staticStart, placeholder.start())));
            plainPath.append(pathTemplate, staticStart, placeholder.start());
            staticStart = placeholder.end();
            String variable = placeholder.group(1).trim();
            if (EXPANSION_OPERATOR.matcher(variable).find()) {
                unsupported.add("Endpoint '" + key + "' uri-template placeholder '" + placeholder.group()
                        + "' uses an RFC 6570 operator or modifier, so this <call> is not converted; manual "
                        + "conversion required.");
                return Optional.empty();
            }
            Optional<String> parameter = resourceParameter(variable, context);
            if (parameter.isPresent()) {
                template.append("${").append(parameter.get()).append("}");
                interpolates = true;
                continue;
            }
            if (context.pathParams().isEmpty() && context.queryParams().isEmpty()) {
                template.append(escapeTemplateText(placeholder.group()));
                plainPath.append(placeholder.group());
                reportWithComment(context, APPROXIMATED_CATEGORY, "Endpoint '" + key + "' uri-template placeholder '"
                        + placeholder.group() + "' has no value here; with no uri.var.* or query.param.* property "
                        + "set, Synapse sends the uri-template unexpanded, which is kept. Set it manually if a "
                        + "mediator provides it at runtime.", call.rawXml());
            } else {
                reportWithComment(context, APPROXIMATED_CATEGORY, "Endpoint '" + key + "' uri-template placeholder '"
                        + placeholder.group() + "' has no value here, so it expands to an empty string; set it "
                        + "manually if a mediator provides it at runtime.", call.rawXml());
            }
        }
        if (!interpolates) {
            plainPath.append(pathTemplate.substring(staticStart));
            return Optional.of(TypeConverter.stringLiteral(plainPath.toString()).toString());
        }
        template.append(escapeTemplateText(pathTemplate.substring(staticStart)));
        return Optional.of(new StringTemplate(template.toString()).toString());
    }

    @NotNull
    private static Optional<String> resourceParameter(String variable, ScopeContext context) {
        Matcher uriVar = URI_VAR.matcher(variable);
        if (uriVar.matches() && context.pathParams().contains(uriVar.group(1))) {
            return Optional.of(uriVar.group(1));
        }
        Matcher queryParam = QUERY_PARAM.matcher(variable);
        if (queryParam.matches() && context.queryParams().contains(queryParam.group(1))) {
            return Optional.of(queryParam.group(1));
        }
        return Optional.empty();
    }

    // A backtick or "${" can't appear literally in a Ballerina template.
    @NotNull
    private static String escapeTemplateText(String text) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '`') {
                escaped.append("${\"`\"}");
            } else if (c == '$' && i + 1 < text.length() && text.charAt(i + 1) == '{') {
                escaped.append("${\"$\"}");
            } else {
                escaped.append(c);
            }
        }
        return escaped.toString();
    }

    @NotNull
    private static Optional<String> payloadExpression(Optional<CallSource> source, ScopeContext context,
                                                      List<String> unsupported) {
        if (source.isEmpty() || BODY.equals(source.get().type())) {
            return Optional.of("ctx.payload");
        }
        CallSource callSource = source.get();
        if (PROPERTY.equals(callSource.type())) {
            if (context.shared().availableDefaultScopeProperties().contains(callSource.value())) {
                return Optional.of("ctx.variables." + callSource.value());
            }
            unsupported.add("The <call> source property '" + callSource.value() + "' is not set by any converted "
                    + "<property> mediator, so this <call> is not converted; manual conversion required.");
            return Optional.empty();
        }
        if (INLINE.equals(callSource.type())) {
            if (callSource.xmlContent()) {
                return Optional.of(new XMLTemplate(escapeTemplateText(callSource.value())).toString());
            }
            String literal = TypeConverter.stringLiteral(callSource.value()).toString();
            return Optional.of(callSource.contentType().toLowerCase(Locale.ROOT).contains("json")
                    ? "check " + literal + ".fromJsonString()" : literal);
        }
        unsupported.add("A <call> source of type '" + callSource.type() + "' is not supported (only body, property "
                + "and inline); manual conversion required.");
        return Optional.empty();
    }

    @NotNull
    private static Optional<String> assignee(Optional<CallTarget> target, List<String> unsupported) {
        if (target.isEmpty() || BODY.equals(target.get().type())) {
            return Optional.of("ctx.payload");
        }
        if (PROPERTY.equals(target.get().type())) {
            return Optional.of("ctx.variables." + target.get().value());
        }
        unsupported.add("A <call> target of type '" + target.get().type() + "' is not supported (only body and "
                + "property); manual conversion required.");
        return Optional.empty();
    }

    // Content-Type/Encoding and framing headers aren't copied back: the payload is decoded.
    // A blocking call fails on non-2xx except 400/409/500, like Axis2 HTTPSender.
    @NotNull
    private static Function callEndpointFunction() {
        return new Function(CALL_FUNCTION, List.of(
                new Parameter("ctx", new BallerinaType("Context")),
                new Parameter("httpClient", new BallerinaType("http:Client")),
                new Parameter("method", BuiltinType.STRING),
                new Parameter("path", BuiltinType.STRING),
                new Parameter("payload", BuiltinType.ANYDATA),
                new Parameter("copyResponseHeaders", BuiltinType.BOOLEAN),
                new Parameter("failOnErrorStatus", BuiltinType.BOOLEAN),
                new Parameter(new BallerinaType("string?"), "contentType", new BallerinaExpression("()"))),
                new BallerinaType("anydata|error"),
                List.<Statement>of(
                        new BallerinaStatement("http:Request request = new;"),
                        new BallerinaStatement("if payload !is () { request.setPayload(payload, contentType); }"),
                        new BallerinaStatement("foreach [string, string] [name, value] in ctx.headers.entries() {"
                                + " request.setHeader(name, value); }"),
                        new BallerinaStatement(
                                "http:Response response = check httpClient->execute(method, path, request);"),
                        new BallerinaStatement("ctx.statusCode = response.statusCode;"),
                        new BallerinaStatement("if failOnErrorStatus && (response.statusCode < 200"
                                + " || response.statusCode >= 300)"
                                + " && [400, 409, 500].indexOf(response.statusCode) is () {"
                                + " return error(string `Transport error: ${response.statusCode}`); }"),
                        new BallerinaStatement("if copyResponseHeaders { map<string> headers = {};"
                                + " foreach string name in response.getHeaderNames() {"
                                + " if [\"content-length\", \"content-type\", \"content-encoding\","
                                + " \"transfer-encoding\", \"connection\", \"keep-alive\", \"date\", \"server\"]"
                                + ".indexOf(name.toLowerAscii()) is () {"
                                + " headers[name] = check response.getHeader(name); } }"
                                + " ctx.headers = headers; }"),
                        new BallerinaStatement("string responseContentType = response.getContentType();"),
                        new BallerinaStatement("if responseContentType == \"\" { return (); }"),
                        new BallerinaStatement("if responseContentType.startsWith(\"application/json\") {"
                                + " return response.getJsonPayload(); }"),
                        new BallerinaStatement("if responseContentType.startsWith(\"application/xml\")"
                                + " || responseContentType.startsWith(\"text/xml\") {"
                                + " return response.getXmlPayload(); }"),
                        new BallerinaStatement("if responseContentType.startsWith(\"text/\") {"
                                + " return response.getTextPayload(); }"),
                        new BallerinaStatement("return response.getBinaryPayload();")));
    }

    private static void reportWithComment(ScopeContext context, String category, String detail, String rawXml) {
        context.statements().add(new Statement.Comment("TODO: " + detail + "\nOriginal Synapse:\n" + rawXml));
        report(context, category, detail, rawXml);
    }

    private static void report(ScopeContext context, String category, String detail, String rawXml) {
        context.shared().reportUnsupported(new UnsupportedEntry(category, CALL_TAG, context.shared().currentFile(),
                detail, rawXml));
    }
}
