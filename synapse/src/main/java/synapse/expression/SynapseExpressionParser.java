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
package synapse.expression;

import org.jetbrains.annotations.NotNull;
import synapse.expression.SynapseExpression.JsonPathExpression;
import synapse.expression.SynapseExpression.Literal;
import synapse.expression.SynapseExpression.PropertyExpression;
import synapse.expression.SynapseExpression.ScopeExpression;
import synapse.expression.SynapseExpression.UnsupportedCall;
import synapse.expression.SynapseExpression.XPathExpression;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses a raw Synapse expression into a {@link SynapseExpression}. Handles both literals (numbers,
 * booleans, quoted strings) and scope/property/XPath references.
 *
 * <p>The forms overlap — an unquoted {@code before} is a valid relative XPath while {@code "before"}
 * is a string literal — so a fixed precedence disambiguate them: quoted string, then boolean, then
 * int, then float, then a {@code $}-prefixed scope reference, and finally a bare XPath rooted at the
 * payload. Function calls become an {@link UnsupportedCall}. The XPath tail is never interpreted here;
 * it is kept verbatim for the {@code ballerina/data.xmldata} runtime engine.
 */
public final class SynapseExpressionParser {

    private static final String BODY_SCOPE = "body";
    private static final String DEFAULT_SCOPE = "ctx";
    private static final char SCOPE_SEPARATOR = ':';
    private static final char PATH_SEPARATOR = '/';

    private static final Pattern INT_PATTERN = Pattern.compile("[+-]?\\d+");
    private static final Pattern FLOAT_PATTERN = Pattern.compile("[+-]?(\\d+\\.\\d*|\\.\\d+|\\d+)([eE][+-]?\\d+)?");

    // get-property('name'), the single-argument default-scope form. Anything else (unrecognized name,
    // or the two-argument get-property('scope', 'name') form) becomes an UnsupportedCall instead of
    // silently falling through to parseLiteral as a string.
    private static final Pattern GET_PROPERTY_PATTERN =
            Pattern.compile("get-property\\(\\s*['\"]([^'\"]*)['\"]\\s*\\)");

    private static final String JSON_EVAL_PREFIX = "json-eval(";
    private static final String JSON_PATH_ROOT = "$";
    private static final Pattern JSON_EVAL_PATTERN = Pattern.compile("json-eval\\(\\s*(.*?)\\s*\\)", Pattern.DOTALL);
    private static final Pattern JSON_PATH_FIELD_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]*");

    // name(...) or prefix:name(...), e.g. fn:concat('a', 'b') or string-length($ctx:x).
    private static final Pattern FUNCTION_CALL_PATTERN =
            Pattern.compile("[A-Za-z_][\\w.-]*(:[A-Za-z_][\\w.-]*)?\\s*\\(.*\\)", Pattern.DOTALL);

    private SynapseExpressionParser() {
    }

    /**
     * @param availableProperties names of the default-scope Synapse properties known to be set
     *                            (via a {@code <property>} mediator, a class mediator, or seeded by the
     *                            converter itself, e.g. {@code ERROR_MESSAGE}) somewhere in the project
     *                            being converted, so a {@code get-property(...)} call referencing one
     *                            resolves to {@code $ctx:name} rather than an {@link UnsupportedCall}.
     */
    @NotNull
    public static SynapseExpression parse(String raw, boolean isLiteral, Set<String> availableProperties) {
        String expression = raw.trim();
        if (isLiteral) {
            return parseLiteral(expression);
        }

        return parseExpression(expression, availableProperties);
    }

    private static Literal parseLiteral(String literal) {
        if ("true".equals(literal) || "false".equals(literal)) {
            return new Literal(Literal.Kind.BOOLEAN, literal);
        }
        if (INT_PATTERN.matcher(literal).matches()) {
            return new Literal(Literal.Kind.INT, literal);
        }
        if (FLOAT_PATTERN.matcher(literal).matches()) {
            return new Literal(Literal.Kind.FLOAT, literal);
        }
        String stringLiteral = literal;
        if (isQuoted(stringLiteral)) {
            stringLiteral = stringLiteral.substring(1, stringLiteral.length() - 1);
        }
        if (isJsonLiteral(stringLiteral)) {
            return new Literal(Literal.Kind.JSON, stringLiteral);
        }
        return new Literal(Literal.Kind.STRING, stringLiteral);
    }

    private static boolean isQuoted(String expression) {
        if (expression.length() < 2) {
            return false;
        }
        char first = expression.charAt(0);
        char last = expression.charAt(expression.length() - 1);
        return (first == '"' || first == '\'') && first == last;
    }

    private static boolean isJsonLiteral(String literal) {
        return (literal.startsWith("{") && literal.endsWith("}")) || 
            (literal.startsWith("[") && literal.endsWith("]"));
    }

    @NotNull
    private static SynapseExpression parseExpression(String expression, Set<String> availableProperties) {
        // A blank expression has no Synapse meaning to replicate, so it is reported like any other unsupported one.
        if (expression.isEmpty()) {
            return new UnsupportedCall(expression);
        }

        if (expression.startsWith("//")) {
            return new XPathExpression(BODY_SCOPE, "", expression);
        }

        if (expression.startsWith("get-property(")) {
            return parseGetProperty(expression, availableProperties);
        }

        if (expression.charAt(0) == '$') {
            String withoutDollar = expression.substring(1);
            int pathStart = withoutDollar.indexOf(PATH_SEPARATOR);
            String head = pathStart >= 0 ? withoutDollar.substring(0, pathStart) : withoutDollar;
            String xpath = pathStart >= 0 ? withoutDollar.substring(pathStart) : "";
    
            int separator = head.indexOf(SCOPE_SEPARATOR);
            String scope = separator >= 0 ? head.substring(0, separator) : head;
            String propertyName = separator >= 0 ? head.substring(separator + 1) : "";
    
            if (!xpath.isEmpty()) {
                return new XPathExpression(scope, propertyName, xpath);
            }
            if (!propertyName.isEmpty()) {
                return new PropertyExpression(scope, propertyName);
            }
            if (scope.equals(BODY_SCOPE)) {
                return new ScopeExpression(BODY_SCOPE);
            }
            return new Literal(Literal.Kind.STRING, expression);
        }

        if (expression.startsWith(JSON_EVAL_PREFIX)) {
            return parseJsonEval(expression);
        }

        // As a literal, it would emit the expression's own source text.
        if (FUNCTION_CALL_PATTERN.matcher(expression).matches()) {
            return new UnsupportedCall(expression);
        }

        return parseLiteral(expression);
    }

    // Only $ and plain dotted fields; indexes, wildcards and filters are unsupported.
    @NotNull
    private static SynapseExpression parseJsonEval(String expression) {
        Matcher matcher = JSON_EVAL_PATTERN.matcher(expression);
        if (!matcher.matches()) {
            return new UnsupportedCall(expression);
        }
        String path = matcher.group(1);
        if (JSON_PATH_ROOT.equals(path)) {
            return new JsonPathExpression(List.of());
        }
        if (!path.startsWith(JSON_PATH_ROOT + ".")) {
            return new UnsupportedCall(expression);
        }
        List<String> fields = List.of(path.substring(JSON_PATH_ROOT.length() + 1).split("\\.", -1));
        if (!fields.stream().allMatch(field -> JSON_PATH_FIELD_PATTERN.matcher(field).matches())) {
            return new UnsupportedCall(expression);
        }
        return new JsonPathExpression(fields);
    }

    // e.g. get-property('ERROR_MESSAGE') -> $ctx:ERROR_MESSAGE, provided ERROR_MESSAGE is actually
    // available in ctx.variables; anything else, including a name not known to be set, becomes an
    // UnsupportedCall instead of a reference that would not compile.
    @NotNull
    private static SynapseExpression parseGetProperty(String expression, Set<String> availableProperties) {
        Matcher matcher = GET_PROPERTY_PATTERN.matcher(expression);
        if (matcher.matches() && availableProperties.contains(matcher.group(1))) {
            return new PropertyExpression(DEFAULT_SCOPE, matcher.group(1));
        }
        return new UnsupportedCall(expression);
    }
}
