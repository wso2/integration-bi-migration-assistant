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
package synapse.converter.bir.endpoints;

import common.BallerinaModel.Expression;
import common.BallerinaModel.Expression.BallerinaExpression;
import common.BallerinaModel.Expression.Check;
import common.BallerinaModel.Expression.MappingConstructor;
import common.BallerinaModel.Expression.MappingConstructor.MappingField;
import common.BallerinaModel.Expression.NewExpression;
import common.BallerinaModel.Expression.StringConstant;
import common.BallerinaModel.Expression.VariableReference;
import common.BallerinaModel.Import;
import common.BallerinaModel.ModuleVar;
import common.ConversionUtils;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.bir.InboundEndpointConverter;
import synapse.model.Synapse.Endpoint;
import synapse.model.Synapse.EndpointAuth;
import synapse.model.Synapse.EndpointAuth.BasicAuth;
import synapse.model.Synapse.EndpointAuth.OAuth;
import synapse.model.Synapse.EndpointLeaf.HttpLeaf;
import synapse.model.Synapse.EndpointTimeout;
import synapse.model.Synapse.OAuthGrant;
import synapse.model.Synapse.Param;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static common.BallerinaModel.TypeDesc.BuiltinType.STRING;

/**
 * Converts a named Synapse {@code <endpoint>} with an {@code <http>} leaf into a module-level {@code http:Client}
 * whose URL and credentials are configurables. The HTTP method and the templated part of {@code uri-template} are
 * applied per call, so they are not part of the client.
 */
final class HttpEndpointConverter {

    private static final String LEGACY_ENCODING_PREFIX = "legacy-encoding:";
    // scheme://authority, then a static path, then whatever follows the first placeholder, query or fragment.
    private static final Pattern URI_TEMPLATE = Pattern.compile("^((?i:https?)://[^/?#{}]+)(/[^?#{}]*)?(.*)$");
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    // Synapse's TimeoutHandler sends both actions to the fault handler; it rejects any other value at deploy time.
    private static final Set<String> FAULTING_RESPONSE_ACTIONS = Set.of("fault", "discard");
    private static final String PAYLOAD_AUTH_MODE = "payload";
    private static final Import HTTP_IMPORT = new Import("ballerina", "http");
    private static final Import OAUTH2_IMPORT = new Import("ballerina", "oauth2");
    private static final String CLIENT_TYPE = "final http:Client";
    private static final List<String> GENERATED_NAME_SUFFIXES = List.of("Url", "Client", "Username", "Password",
            "TokenUrl", "RefreshToken", "ClientId", "ClientSecret");
    private static final List<String> DEPLOY_TIME_REFERENCE_PREFIXES = List.of("$SYSTEM:", "$FILE:", "$CUSTOM_",
            "${configs.");
    static final String UNSUPPORTED_CATEGORY = "Unsupported endpoint configuration";
    private static final String APPROXIMATED_CATEGORY = "Approximated endpoint configuration";

    private HttpEndpointConverter() {
    }

    static void convert(Endpoint endpoint, HttpLeaf http, ConversionContext context) {
        if (isDeployTimeReference(http.uriTemplate())) {
            report(context, UNSUPPORTED_CATEGORY, "http", "Endpoint '" + endpoint.name() + "' uri-template '"
                    + http.uriTemplate() + "' is resolved from server configuration at deploy time, so no "
                    + "http:Client is generated; manual conversion required.", endpoint.rawXml());
            return;
        }
        Optional<String> baseUrl = staticBaseUrl(http.uriTemplate());
        if (baseUrl.isEmpty()) {
            report(context, UNSUPPORTED_CATEGORY, "http", "Endpoint '" + endpoint.name()
                    + "' uri-template has no static scheme://host base URL, so no http:Client is generated; "
                    + "manual conversion required.", endpoint.rawXml());
            return;
        }

        String baseName = uniqueBaseName(endpoint, context);
        String urlVar = baseName + "Url";
        context.addModuleVar(ModuleVar.configurable(urlVar, STRING, stringLiteral(baseUrl.get())));

        List<MappingField> config = new ArrayList<>();
        endpoint.timeout().flatMap(timeout -> timeoutSeconds(endpoint, timeout, context))
                .ifPresent(seconds -> config.add(new MappingField("timeout", new BallerinaExpression(seconds))));
        http.auth().flatMap(auth -> authConfig(endpoint, auth, baseName, context))
                .ifPresent(auth -> config.add(new MappingField("auth", auth)));

        List<Expression> args = new ArrayList<>(List.of(new VariableReference(urlVar)));
        if (!config.isEmpty()) {
            args.add(new MappingConstructor(config));
        }
        context.addModuleVar(new ModuleVar(baseName + "Client", CLIENT_TYPE, new Check(new NewExpression(args))));
        context.addImports(ConversionContext.MAIN_BAL_FILE, List.of(HTTP_IMPORT));
    }

    // Claims every name the endpoint could generate, so the choice doesn't depend on which grant or auth it uses,
    // and checks them against the module-level names of sequences and inbound endpoints in any conversion order.
    @NotNull
    private static String uniqueBaseName(Endpoint endpoint, ConversionContext context) {
        Set<String> otherArtifactNames = context.dependencyGraph().nodes().keySet().stream()
                .flatMap(artifact -> switch (artifact.kind()) {
                    case SEQUENCE -> Stream.of(artifact.name());
                    case INBOUND_ENDPOINT -> InboundEndpointConverter.generatedNames(artifact.name()).stream();
                    default -> Stream.<String>empty();
                })
                .collect(Collectors.toSet());
        String candidate = ConversionUtils.convertToCamelCaseIdentifier(endpoint.name());
        String baseName = candidate;
        for (int suffix = 2; !reserveGeneratedNames(baseName, otherArtifactNames, context); suffix++) {
            baseName = candidate + suffix;
        }
        return baseName;
    }

    private static boolean reserveGeneratedNames(String baseName, Set<String> otherArtifactNames,
                                                 ConversionContext context) {
        List<String> names = GENERATED_NAME_SUFFIXES.stream().map(suffix -> baseName + suffix).toList();
        return names.stream().noneMatch(otherArtifactNames::contains) && context.reserveEndpointNames(names);
    }

    // The base is everything up to the first placeholder, query or fragment, cut back to a whole path segment.
    @NotNull
    private static Optional<String> staticBaseUrl(String uriTemplate) {
        String template = uriTemplate.startsWith(LEGACY_ENCODING_PREFIX)
                ? uriTemplate.substring(LEGACY_ENCODING_PREFIX.length()) : uriTemplate;
        Matcher matcher = URI_TEMPLATE.matcher(template.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String path = Optional.ofNullable(matcher.group(2)).orElse("");
        String rest = matcher.group(3);
        if (rest.startsWith("{")) {
            if (path.isEmpty()) {
                return Optional.empty();
            }
            path = path.substring(0, path.lastIndexOf('/'));
        }
        return Optional.of(matcher.group(1) + path.replaceAll("/+$", ""));
    }

    @NotNull
    private static Optional<String> timeoutSeconds(Endpoint endpoint, EndpointTimeout timeout,
                                                   ConversionContext context) {
        if (timeout.duration().isEmpty()) {
            return Optional.empty();
        }
        if (!DIGITS.matcher(timeout.duration()).matches()) {
            report(context, UNSUPPORTED_CATEGORY, "duration", "Endpoint '" + endpoint.name()
                    + "' timeout duration '" + timeout.duration() + "' is evaluated per message; the generated "
                    + "http:Client keeps its default timeout. Manual conversion required.", endpoint.rawXml());
            return Optional.empty();
        }
        String action = timeout.responseAction().toLowerCase(Locale.ROOT);
        if (action.isEmpty()) {
            report(context, APPROXIMATED_CATEGORY, "responseAction", "Endpoint '" + endpoint.name()
                    + "' sets a timeout duration without a responseAction, so Synapse drops a timed-out message "
                    + "without running the fault sequence; the generated http:Client keeps its default timeout, "
                    + "after which the call fails.", endpoint.rawXml());
            return Optional.empty();
        }
        if (!FAULTING_RESPONSE_ACTIONS.contains(action)) {
            report(context, UNSUPPORTED_CATEGORY, "responseAction", "Endpoint '" + endpoint.name()
                    + "' timeout responseAction '" + timeout.responseAction() + "' is not accepted by Synapse "
                    + "(only 'discard' and 'fault'); the generated http:Client keeps its default timeout.",
                    endpoint.rawXml());
            return Optional.empty();
        }
        return Optional.of(new BigDecimal(timeout.duration()).movePointLeft(3).stripTrailingZeros()
                .toPlainString());
    }

    @NotNull
    private static Optional<Expression> authConfig(Endpoint endpoint, EndpointAuth auth, String baseName,
                                                   ConversionContext context) {
        if (authValues(auth).anyMatch(HttpEndpointConverter::isExpression)) {
            report(context, UNSUPPORTED_CATEGORY, "authentication", "Endpoint '" + endpoint.name()
                    + "' resolves its credentials from a per-message expression, so no auth configuration is "
                    + "generated; manual conversion required.", endpoint.rawXml());
            return Optional.empty();
        }
        return Optional.of(switch (auth) {
            case BasicAuth basicAuth -> new MappingConstructor(List.of(
                    configurableField(endpoint, context, "username", baseName + "Username", basicAuth.username()),
                    configurableField(endpoint, context, "password", baseName + "Password", basicAuth.password())));
            case OAuth oauth -> oauthConfig(endpoint, oauth, baseName, context);
        });
    }

    // Values wrapped in braces are Synapse expressions that OAuthUtils / BasicAuthHandler evaluate per message.
    @NotNull
    private static Stream<String> authValues(EndpointAuth auth) {
        return switch (auth) {
            case BasicAuth basicAuth -> Stream.of(basicAuth.username(), basicAuth.password());
            case OAuth oauth -> Stream.concat(Stream.of(oauth.tokenUrl(), oauth.clientId(), oauth.clientSecret(),
                    oauth.username(), oauth.password(), oauth.refreshToken(), oauth.authMode()),
                    oauth.requestParameters().stream().map(Param::value));
        };
    }

    private static boolean isExpression(String value) {
        return value.length() > 1 && value.startsWith("{") && value.endsWith("}");
    }

    @NotNull
    private static Expression oauthConfig(Endpoint endpoint, OAuth oauth, String baseName,
                                          ConversionContext context) {
        // ballerina/oauth2 ClientOAuth2Provider.init fetches a token eagerly and panics on failure; Synapse's
        // OAuthHandler only fetches one when a message goes through the endpoint.
        report(context, APPROXIMATED_CATEGORY, "oauth", "Endpoint '" + endpoint.name() + "' uses OAuth: the "
                + "generated http:Client fetches a token from its token endpoint when the program starts (Synapse "
                + "fetches it on the first call), so an unreachable token endpoint stops the program from starting.",
                endpoint.rawXml());
        List<MappingField> fields = new ArrayList<>();
        if (oauth.grant() == OAuthGrant.AUTHORIZATION_CODE) {
            report(context, APPROXIMATED_CATEGORY, "authorizationCode", "Endpoint '" + endpoint.name()
                    + "' uses the OAuth authorizationCode grant, which Synapse runs as a refresh-token grant "
                    + "against tokenUrl; it is generated as an http:OAuth2RefreshTokenGrantConfig.",
                    endpoint.rawXml());
            fields.add(configurableField(endpoint, context, "refreshUrl", baseName + "TokenUrl", oauth.tokenUrl()));
            fields.add(configurableField(endpoint, context, "refreshToken", baseName + "RefreshToken",
                    oauth.refreshToken()));
        } else {
            fields.add(configurableField(endpoint, context, "tokenUrl", baseName + "TokenUrl", oauth.tokenUrl()));
        }
        if (oauth.grant() == OAuthGrant.PASSWORD_CREDENTIALS) {
            fields.add(configurableField(endpoint, context, "username", baseName + "Username", oauth.username()));
            fields.add(configurableField(endpoint, context, "password", baseName + "Password", oauth.password()));
        }
        fields.add(configurableField(endpoint, context, "clientId", baseName + "ClientId", oauth.clientId()));
        fields.add(configurableField(endpoint, context, "clientSecret", baseName + "ClientSecret",
                oauth.clientSecret()));
        List<MappingField> optionalParams = new ArrayList<>();
        for (Param param : oauth.requestParameters()) {
            if (isDeployTimeReference(param.value())) {
                report(context, UNSUPPORTED_CATEGORY, "parameter", "Endpoint '" + endpoint.name()
                        + "' OAuth request parameter '" + param.name() + "' is resolved from server configuration ('"
                        + param.value() + "') at deploy time, so it is left out of optionalParams; manual "
                        + "conversion required.", endpoint.rawXml());
            } else {
                optionalParams.add(new MappingField(stringLiteral(param.name()).toString(),
                        stringLiteral(param.value())));
            }
        }
        if (!optionalParams.isEmpty()) {
            fields.add(new MappingField("optionalParams", new MappingConstructor(optionalParams)));
        }
        if (PAYLOAD_AUTH_MODE.equalsIgnoreCase(oauth.authMode())) {
            fields.add(new MappingField("credentialBearer", new VariableReference("oauth2:POST_BODY_BEARER")));
            context.addImports(ConversionContext.MAIN_BAL_FILE, List.of(OAUTH2_IMPORT));
        }
        return new MappingConstructor(fields);
    }

    // A deploy-time reference has no value in the XML, so its configurable gets an empty default to fill in.
    @NotNull
    private static MappingField configurableField(Endpoint endpoint, ConversionContext context, String field,
                                                  String varName, String value) {
        String defaultValue = value;
        if (isDeployTimeReference(value)) {
            report(context, APPROXIMATED_CATEGORY, field, "Endpoint '" + endpoint.name() + "' " + field + " '" + value
                    + "' is resolved from server configuration at deploy time; set the configurable '" + varName
                    + "' in Config.toml.", endpoint.rawXml());
            defaultValue = "";
        }
        context.addModuleVar(ModuleVar.configurable(varName, STRING, stringLiteral(defaultValue)));
        return new MappingField(field, new VariableReference(varName));
    }

    // The forms Synapse's ResolverFactory substitutes when the endpoint is deployed.
    private static boolean isDeployTimeReference(String value) {
        return DEPLOY_TIME_REFERENCE_PREFIXES.stream().anyMatch(value::startsWith);
    }

    @NotNull
    private static StringConstant stringLiteral(String value) {
        StringBuilder literal = new StringBuilder();
        value.codePoints().forEach(codePoint -> {
            switch (codePoint) {
                case '\\' -> literal.append("\\\\");
                case '"' -> literal.append("\\\"");
                case '\n' -> literal.append("\\n");
                case '\r' -> literal.append("\\r");
                case '\t' -> literal.append("\\t");
                default -> {
                    if (Character.isISOControl(codePoint)) {
                        literal.append(String.format(Locale.ROOT, "\\u{%X}", codePoint));
                    } else {
                        literal.appendCodePoint(codePoint);
                    }
                }
            }
        });
        return new StringConstant(literal.toString());
    }

    static void report(ConversionContext context, String category, String tag, String detail,
                               String rawXml) {
        context.reportUnsupported(new UnsupportedEntry(category, tag, context.currentFile(), detail, rawXml));
    }
}
