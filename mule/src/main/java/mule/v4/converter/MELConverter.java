/*
 *  Copyright (c) 2025, WSO2 LLC. (http://www.wso2.com).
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
package mule.v4.converter;

import mule.v4.Constants;
import mule.v4.Context;
import mule.v4.ConversionUtils;
import mule.v4.dataweave.converter.DWUtils;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static common.BallerinaModel.Function;
import static common.BallerinaModel.Import;
import static common.BallerinaModel.Parameter;
import static common.ConversionUtils.stmtFrom;
import static common.ConversionUtils.typeFrom;
import static mule.v4.ConversionUtils.getAttrVal;
import static mule.v4.ConversionUtils.isTokenChar;

public class MELConverter {

    private static final Pattern UNBRACED_OBJECT_KEY =
            Pattern.compile("(\"[^\"]*\"|'[^']*'|[A-Za-z_][A-Za-z0-9_]*)\\s*:(?!:)");
    private static final Pattern DEFAULT_OPERATOR = Pattern.compile("default(?![\\w.])");
    private static final Map<String, String> STRING_FUNCTIONS =
            Map.of("lower", "toLowerAscii", "upper", "toUpperAscii", "trim", "trim");
    private static final Set<String> KEYWORDS_BEFORE_PARENTHESIS =
            Set.of("if", "else", "unless", "and", "or", "not", "default", "map", "filter", "do");
    private static final Set<String> STRING_COERCIBLE_TYPES = Set.of("String", "Boolean", "Number");

    private static String normalize(String melExpr) {
        String normalizedExpr = melExpr.trim();
        if (normalizedExpr.startsWith("output")) {
            int dashIndex = normalizedExpr.indexOf("---");
            if (dashIndex != -1) {
                normalizedExpr = normalizedExpr.substring(dashIndex + 3).trim();
            }
        }
        normalizedExpr = normalizedExpr.replace("Mule::p(", "p(");
        return wrapUnbracedSingleFieldObject(normalizedExpr);
    }

    // DataWeave lets a single-field object omit its braces, e.g. #["key" : value]; Ballerina needs them.
    private static String wrapUnbracedSingleFieldObject(String expr) {
        return UNBRACED_OBJECT_KEY.matcher(expr).lookingAt() ? "{" + expr + "}" : expr;
    }

    /**
     * Converts a MEL expression to a Ballerina expression.
     *
     * @param ctx              Mule to bal converter data
     * @param mel              MEL expression to convert (in form #[...])
     * @param addToStringCalls flag to add toString() calls to converted tokens
     * @return equivalent Ballerina expression
     * @throws ScriptConversionException if conversion fails
     */
    public static String convertMELToBal(Context ctx, String mel, boolean addToStringCalls)
            throws ScriptConversionException {
        try {
            return convertMELToBalInner(ctx, mel, addToStringCalls);
        } catch (Exception e) {
            throw new ScriptConversionException(mel, e);
        }
    }

    private static String convertMELToBalInner(Context ctx, String mel, boolean addToStringCalls)
            throws ScriptConversionException {
        if (!mel.startsWith("#[") || !mel.endsWith("]")) {
            throw new IllegalArgumentException("Invalid MEL expression format: " + mel);
        }

        String melExpr = mel.substring(2, mel.length() - 1).trim();

        return melToBalExpr(ctx, addToStringCalls, melExpr);
    }

    private static @NotNull String melToBalExpr(Context ctx, boolean addToStringCalls, String melExpr)
            throws ScriptConversionException {
        melExpr = normalize(melExpr);
        // Handle empty expression
        if (melExpr.isEmpty()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        StringBuilder token = new StringBuilder();

        for (int i = 0; i < melExpr.length(); i++) {
            char currentChar = melExpr.charAt(i);
            String rest = melExpr.substring(i);
            if (rest.startsWith("!isEmpty") || rest.startsWith("isEmpty")) {
                var res = processIsEmpty(ctx, melExpr, i, currentChar == '!');
                result.append(res.expression);
                i = res.next;
                continue;
            }

            String tokenStr = token.toString();
            if (isQuote(currentChar)) {
                // Handle string literals
                processToken(token, result, addToStringCalls);
                i = processStringLiteral(ctx, melExpr, i, result);
                continue;
            }

            if (currentChar == '.' || currentChar == '[') {
                if (isAttributesToken(tokenStr)) {
                    // We reach here for two kinds of syntax.
                    // 1. attributes.queryParams.foo
                    // 2. attributes['queryParams'].foo
                    i = processAttributes(ctx, melExpr, i, tokenStr, result, addToStringCalls);
                    token.setLength(0);
                    continue;
                }
                if (isVarsToken(tokenStr)) {
                    // We reach here for two kinds of syntax.
                    // 1. vars.foo
                    // 2. vars['foo']
                    i = processVars(melExpr, i, tokenStr, result, addToStringCalls);
                    token.setLength(0);
                    continue;
                }
            }

            if (currentChar == '(') {
                if (isConditionalFieldGen(melExpr.substring(i))) {
                    var res = processConditionalFieldGen(ctx, addToStringCalls, melExpr, i);
                    result.append(res.expression);
                    i = res.next;
                    continue;
                }
                if (STRING_FUNCTIONS.containsKey(tokenStr)) {
                    String before = melExpr.substring(0, i).stripTrailing();
                    var res = processStringFunction(ctx, melExpr,
                            before.substring(0, before.length() - tokenStr.length()), i,
                            STRING_FUNCTIONS.get(tokenStr));
                    result.append(res.expression);
                    token.setLength(0);
                    i = res.next;
                    continue;
                }
                if (i + 1 < melExpr.length() && isQuote(melExpr.charAt(i + 1)) && tokenStr.equals("p")) {
                    i = processPPropAccess(ctx, melExpr, i, tokenStr, result);
                    token.setLength(0);
                    continue;
                }
                if (tokenStr.equals("exception.causedBy")) {
                    // Handle choice-exception conditions like exception.causedBy(java.lang.NullPointerException)
                    i = processExceptionCausedBy(melExpr, i, tokenStr, result);
                    token.setLength(0);
                    continue;
                }
                ParenthesisContent args = extractParenthesisContent(melExpr, i);
                if (tokenStr.equals("now") && args.content.isEmpty()) {
                    ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_TIME));
                    result.append("time:utcToString(time:utcNow())");
                    token.setLength(0);
                    i = args.endIndex - 1;
                    continue;
                }
                if (isFunctionName(tokenStr)) {
                    throw new UnsupportedOperationException("function call not supported: " + tokenStr);
                }
            }

            if (currentChar == '[' && !token.isEmpty()) {
                // Handle general array access like payload[0].lat
                processToken(token, result, false); // Don't add toString here
                i = processArrayAccess(melExpr, i, result);
                continue;
            }

            if (currentChar == '+' && i + 1 < melExpr.length() && melExpr.charAt(i + 1) == '+') {
                // e.g. melExpr = "payload ++ 'foo' ++ 'bar'"
                i++; // Skip the next '+'
            }

            // Build tokens for identifiers and keywords
            if (isTokenChar(currentChar)) {
                token.append(currentChar);
            } else if (addToStringCalls && "as".contentEquals(token)) {
                i = skipStringTypeCoercion(melExpr, i);
                token.setLength(0);
            } else if (Character.isWhitespace(currentChar) && isFunctionName(tokenStr)
                    && melExpr.substring(i).stripLeading().startsWith("(")) {
                continue;
            } else {
                switch (token.toString()) {
                    case "and" -> result.append("&&");
                    case "or" -> result.append("||");
                    case "default" -> result.append(" ?: ");
                    case "map" -> result.append(".map(");
                    case "contains" -> {
                        throw new UnsupportedOperationException("query operations not supported");
                    }
                    case Constants.CORRELATION_ID_REF -> {
                        result.append(convertCorrelationId(melExpr.substring(i), addToStringCalls));
                        result.append(currentChar);
                    }
                    default -> {
                        processToken(token, result, addToStringCalls);
                        result.append(currentChar);
                    }
                }
                token.setLength(0);
            }
        }

        // Process any remaining token
        processToken(token, result, addToStringCalls);

        return result.toString();
    }

    // The operand is stringified because these Ballerina methods are defined only on string. Like a header access, a
    // nil operand stays nil where keepsNil allows it, since DataWeave's string functions return null for null.
    private static ExpressionResult processStringFunction(Context ctx, String melExpr, String beforeCall,
                                                          int openParenPos, String balMethod)
            throws ScriptConversionException {
        ParenthesisContent content = extractParenthesisContent(melExpr, openParenPos);
        String operand = melToBalExpr(ctx, true, content.content);
        String receiver = DWUtils.parenthesisNeeded(operand) ? "(" + operand + ")" : operand;
        String call = "%s.%s()".formatted(receiver, balMethod);
        if (keepsNil(beforeCall, melExpr.substring(content.endIndex))) {
            String nilableOperand = melToBalExpr(ctx, false, content.content);
            if (!DWUtils.parenthesisNeeded(nilableOperand)) {
                call = "(%s is () ? () : %s)".formatted(nilableOperand, call);
            }
        }
        return new ExpressionResult(call, content.endIndex - 1);
    }

    private static boolean isFunctionName(String token) {
        return !token.isEmpty() && (Character.isLetter(token.charAt(0)) || token.charAt(0) == '_')
                && !KEYWORDS_BEFORE_PARENTHESIS.contains(token);
    }

    // A whole value that ends up as a string is assumed to already be in the canonical text form of one of these
    // types, so dropping the coercion keeps it. Mule would normalise other forms (e.g. "007" as Number sends "7"),
    // which is not reproduced. Inside a larger expression the coerced type matters, and a format option changes the
    // value, so neither can be dropped.
    private static int skipStringTypeCoercion(String melExpr, int startPos) {
        int typeEnd = readCoercionType(melExpr, startPos);
        int next = skipEnclosingParens(melExpr, startPos - "as".length(), typeEnd);
        if (next < melExpr.length() && ",}".indexOf(melExpr.charAt(next)) < 0) {
            throw notWholeValueCoercion();
        }
        return typeEnd - 1;
    }

    private static int readCoercionType(String expr, int startPos) {
        int typeStart = skipWhitespace(expr, startPos);
        int i = typeStart;
        while (i < expr.length() && isTokenChar(expr.charAt(i))) {
            i++;
        }
        String type = expr.substring(typeStart, i);
        if (!STRING_COERCIBLE_TYPES.contains(type)) {
            throw new UnsupportedOperationException("type coercion to '" + type + "' not supported");
        }
        return i;
    }

    // Parentheses that wrap the whole value, e.g. "key": (vars.x as String), keep the coercion on a whole value
    private static int skipEnclosingParens(String melExpr, int asStart, int typeEnd) {
        int next = skipWhitespace(melExpr, typeEnd);
        int open = asStart;
        boolean enclosed = false;
        while (next < melExpr.length() && melExpr.charAt(next) == ')') {
            int outer = findUnmatchedOpenParen(melExpr, open);
            if (outer < 0 || enclosed && !melExpr.substring(outer + 1, open).isBlank()) {
                throw notWholeValueCoercion();
            }
            open = outer;
            enclosed = true;
            next = skipWhitespace(melExpr, next + 1);
        }
        if (enclosed) {
            String before = melExpr.substring(0, open).stripTrailing();
            if (!before.isEmpty() && !before.endsWith(":")) {
                throw notWholeValueCoercion();
            }
        }
        return next;
    }

    private static int findUnmatchedOpenParen(String expr, int end) {
        int depth = 0;
        for (int i = end - 1; i >= 0; i--) {
            char c = expr.charAt(i);
            if (c == ')') {
                depth++;
            } else if (c == '(') {
                if (depth == 0) {
                    return i;
                }
                depth--;
            }
        }
        return -1;
    }

    private static UnsupportedOperationException notWholeValueCoercion() {
        return new UnsupportedOperationException("type coercion is only supported on a whole value");
    }

    private static int skipWhitespace(String expr, int startPos) {
        int i = startPos;
        while (i < expr.length() && Character.isWhitespace(expr.charAt(i))) {
            i++;
        }
        return i;
    }

    // An object key keeps its name, and a default needs an optional operand
    private static String convertCorrelationId(String rest, boolean addToStringCalls) {
        String next = rest.stripLeading();
        if (next.startsWith(":") && !next.startsWith("::")) {
            return Constants.CORRELATION_ID_REF;
        }
        if (DEFAULT_OPERATOR.matcher(next).lookingAt()) {
            return Constants.NILABLE_CORRELATION_ID;
        }
        return convertMuleTokenToBallerina(Constants.CORRELATION_ID_REF, addToStringCalls);
    }

    private static boolean isConditionalFieldGen(String expr) {
        if (expr.isEmpty()) {
            return false;
        }

        int i = 0;
        // Extract first group: if starts with '(', go until corresponding ')', else
        // until next whitespace
        if (expr.charAt(0) == '(') {
            ParenthesisContent result = extractParenthesisContent(expr, 0);
            i = result.endIndex();
        } else {
            // Extract until next whitespace
            while (i < expr.length() && !Character.isWhitespace(expr.charAt(i))) {
                i++;
            }
        }

        // Skip whitespace and check if the next token is "if"
        while (i < expr.length() && Character.isWhitespace(expr.charAt(i))) {
            i++;
        }
        return expr.substring(i).startsWith("if");
    }

    private static ExpressionResult processIsEmpty(Context ctx, String melExpr, int startPos,
                                                   boolean invert) throws ScriptConversionException {
        int i = startPos;
        while (melExpr.charAt(i) != '(') {
            i++;
        }
        ParenthesisContent content = extractParenthesisContent(melExpr, i);
        String expr = melToBalExpr(ctx, true, content.content);
        if (invert) {
            expr = "%s != \"\"".formatted(expr);
        } else {
            expr = "%s == \"\"".formatted(expr);
        }
        return new ExpressionResult(expr, content.endIndex);
    }

    private static ExpressionResult processConditionalFieldGen(Context ctx, boolean addToStringCalls, String melExpr,
                                                               int startPos) throws ScriptConversionException {
        int i = startPos;
        String valuePart = "";
        String conditionPart = "";

        // Extract first group: if starts with '(', go until corresponding ')', else
        // until next whitespace
        if (i < melExpr.length() && melExpr.charAt(i) == '(') {
            ParenthesisContent firstGroup = extractParenthesisContent(melExpr, i);
            valuePart = firstGroup.content();
            i = firstGroup.endIndex();
        } else {
            // Extract until next whitespace
            int start = i;
            while (i < melExpr.length() && !Character.isWhitespace(melExpr.charAt(i))) {
                i++;
            }
            valuePart = melExpr.substring(start, i);
        }

        // Skip whitespace after first group
        while (i < melExpr.length() && Character.isWhitespace(melExpr.charAt(i))) {
            i++;
        }

        if (i < melExpr.length() && melExpr.substring(i).startsWith("if")) {
            // Skip "if"
            i += 2;
            // Skip whitespace after "if"
            while (i < melExpr.length() && Character.isWhitespace(melExpr.charAt(i))) {
                i++;
            }
            // Check if next char is '('
            if (i < melExpr.length() && melExpr.charAt(i) == '(') {
                // Extract content inside parentheses
                ParenthesisContent secondGroup = extractParenthesisContent(melExpr, i);
                conditionPart = secondGroup.content();
                i = secondGroup.endIndex();
            } else {
                // Extract until next space
                int start = i;
                while (i < melExpr.length() && !Character.isWhitespace(melExpr.charAt(i))) {
                    i++;
                }
                conditionPart = melExpr.substring(start, i);
            }
        }

        int endIndex = i;

        // Extract key and expression from valuePart (format: "$key" : expr)
        String key = "";
        String ifTrue = "";
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("\"(.+)\"\\s*:\\s*(\\S*)");
        java.util.regex.Matcher matcher = pattern.matcher(valuePart);
        if (matcher.find()) {
            key = matcher.group(1);
            ifTrue = matcher.group(2).trim();
        }

        // TODO: Convert valuePart and conditionPart to Ballerina and return
        String expression = "\"%s\" : %s ? %s : ()".formatted(key, melToBalExpr(ctx, addToStringCalls, conditionPart),
                melToBalExpr(ctx, addToStringCalls, ifTrue));
        if (!melExpr.substring(endIndex).trim().startsWith("}")) {
            expression += ",";
        }
        return new ExpressionResult(expression, endIndex);
    }

    private record ExpressionResult(String expression, int next) {

    }

    private record ParenthesisContent(String content, int endIndex) {

    }

    private static ParenthesisContent extractParenthesisContent(String expr, int startPos) {
        if (startPos >= expr.length() || expr.charAt(startPos) != '(') {
            return new ParenthesisContent("", startPos);
        }

        int depth = 0;
        int i = startPos;
        int startFirst = i;
        char openQuote = 0;
        while (i < expr.length()) {
            char c = expr.charAt(i);
            if (openQuote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == openQuote) {
                    openQuote = 0;
                }
            } else if (isQuote(c)) {
                openQuote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    String content = expr.substring(startFirst + 1, i).trim();
                    int endIndex = i + 1; // Position after closing ')'
                    return new ParenthesisContent(content, endIndex);
                }
            }
            i++;
        }

        // No matching closing parenthesis found
        return new ParenthesisContent("", expr.length());
    }
    private static boolean isAttributesToken(String token) {
        return token.equals("message.attributes") || token.equals("attributes");
    }

    private static boolean isVarsToken(String token) {
        return token.equals("vars");
    }

    private static boolean isQuote(char c) {
        return c == '\'' || c == '\"';
    }

    private static int processStringLiteral(Context ctx, String melExpr, int startPos,
            StringBuilder result)
            throws ScriptConversionException {
        char startingChar = melExpr.charAt(startPos);
        int i = startPos + 1;

        // Handle empty string
        if (i < melExpr.length() && melExpr.charAt(i) == startingChar) {
            result.append("\"\"");
            return i;
        }

        StringBuilder stringLiteral = new StringBuilder();
        while (i < melExpr.length()) {
            char currentChar = melExpr.charAt(i);
            if (currentChar == startingChar) {
                break;
            }

            // Escape quotes in string literals
            if (isQuote(currentChar)) {
                stringLiteral.append("\\");
            }
            stringLiteral.append(currentChar);
            i++;
        }

        result.append(getAttrVal(ctx, stringLiteral.toString()));
        return i;
    }

    private static int processPPropAccess(Context ctx, String melExpr, int startPos, String baseToken,
                                          StringBuilder result) {
        StringBuilder externalPropName = new StringBuilder();
        int i = startPos;

        assert melExpr.charAt(i) == '(';
        assert isQuote(melExpr.charAt(i + 1));
        i = i + 2; // Skip open paren and starting quote

        while (i < melExpr.length() && !isQuote(melExpr.charAt(i))) {
            externalPropName.append(melExpr.charAt(i));
            i++;
        }

        if (i < melExpr.length() && isQuote(melExpr.charAt(i))) {
            i++; // Skip the ending quote
        }

        if (i < melExpr.length() && melExpr.charAt(i) == ')') {
            i++; // Skip the closing parenthesis
        }

        String configVarName = ConversionUtils.processPropertyName(ctx, externalPropName.toString());
        result.append(configVarName);

        i--; // Adjust for the next iteration
        return i;
    }

    private static int processExceptionCausedBy(String melExpr, int startPos, String baseToken, StringBuilder result) {
        StringBuilder javaExceptionRef = new StringBuilder();
        int i = startPos;

        assert melExpr.charAt(i) == '(';
        i++; // Skip the opening parenthesis

        while (i < melExpr.length() && isTokenChar(melExpr.charAt(i))) {
            javaExceptionRef.append(melExpr.charAt(i));
            i++;
        }

        if (i < melExpr.length() && melExpr.charAt(i) == ')') {
            i++; // Skip the closing parenthesis
        }

        result.append(Constants.ON_FAIL_ERROR_VAR_REF).append(".message() == ")
                .append("\"").append(javaExceptionRef).append("\"");

        i--; // Adjust for the next iteration
        return i;
    }

    private static int processVars(String melExpr, int startPos, String baseToken, StringBuilder result,
                                   boolean addToStringCalls) {
        StringBuilder varNameToken = new StringBuilder();
        int i = startPos;

        char c = melExpr.charAt(i);
        if (c == '[') {
            i++; // Skip the opening bracket
            i++; // Skip the opening quote
        } else if (c == '.') {
            i++; // Skip the dot
        } else {
            throw new IllegalStateException("Unexpected character: " + c);
        }

        while (i < melExpr.length() && isTokenChar(melExpr.charAt(i))) {
            varNameToken.append(melExpr.charAt(i));
            i++;
        }

        if (i < melExpr.length() && melExpr.charAt(i) == '\'') {
            i++; // Skip the closing quote
            i++; // Skip the closing bracket
        }

        String varName = ConversionUtils.convertToBalIdentifier(varNameToken.toString());
        result.append(Constants.VARS_FIELD_ACCESS).append("?.").append(varName);
        if (addToStringCalls) {
            result.append(".toString()");
        }

        i--; // Adjust for the next iteration
        return i;
    }

    private static int processArrayAccess(String melExpr, int startBracketPos, StringBuilder result) {
        int i = startBracketPos;
        int bracketDepth = 0;
        StringBuilder arrayAccessStr = new StringBuilder();

        // Capture the entire array access expression, could be nested
        do {
            char current = melExpr.charAt(i);
            arrayAccessStr.append(current);

            if (current == '[') {
                bracketDepth++;
            } else if (current == ']') {
                bracketDepth--;
            }

            i++;
        } while (i < melExpr.length() && bracketDepth > 0);

        // Check if this is followed by a property access
        boolean hasPropertyAccess = false;
        String propertyName = "";
        if (i < melExpr.length() && melExpr.charAt(i) == '.') {
            hasPropertyAccess = true;
            i++; // Skip the dot

            // Capture the property name
            StringBuilder propName = new StringBuilder();
            while (i < melExpr.length() && isTokenChar(melExpr.charAt(i))) {
                propName.append(melExpr.charAt(i));
                i++;
            }
            propertyName = propName.toString();
        }

        // Generate Ballerina code for array access
        if (hasPropertyAccess) {
            // For patterns like payload[0].lat -> (check ctx.payload.ensureType(jsonMap))[0].get("lat")
            result.append(arrayAccessStr).append(".get(\"").append(propertyName).append("\")");
        } else {
            // For simple array access like payload[0]
            result.append(arrayAccessStr);
        }

        i--; // Adjust for loop increment
        return i;
    }

    private static int processAttributes(Context ctx, String melExpr, int startPos, String baseToken,
                                         StringBuilder result, boolean addToStringCalls) {
        StringBuilder attributeKeyToken = new StringBuilder();
        int i = startPos;

        char c = melExpr.charAt(i);
        if (c == '[') {
            i++; // Skip the opening bracket
            i++; // Skip the opening quote
        } else if (c == '.') {
            i++; // Skip the dot
        } else {
            throw new IllegalStateException("Unexpected character: " + c);
        }

        while (i < melExpr.length() && isTokenChar(melExpr.charAt(i)) && melExpr.charAt(i) != '.') {
            attributeKeyToken.append(melExpr.charAt(i));
            i++;
        }

        if (i < melExpr.length() && melExpr.charAt(i) == '\'') {
            i++; // Skip the closing quote
            i++; // Skip the closing bracket
        }

        // Capture param access if present (e.g., attributes.uriParams.paramName, attributes.headers.'param-name')
        StringBuilder paramAccessToken = new StringBuilder();
        if (i + 1 < melExpr.length() && (melExpr.charAt(i) == '.' || melExpr.charAt(i) == '[')
                && isQuote(melExpr.charAt(i + 1))) {
            boolean isBracketSelector = melExpr.charAt(i) == '[';
            char quote = melExpr.charAt(i + 1);
            i += 2; // Skip the selector and the opening quote
            while (i < melExpr.length() && melExpr.charAt(i) != quote) {
                paramAccessToken.append(melExpr.charAt(i));
                i++;
            }
            i++; // Skip the closing quote
            if (isBracketSelector && i < melExpr.length() && melExpr.charAt(i) == ']') {
                i++; // Skip the closing bracket
            }
        } else if (i < melExpr.length() && melExpr.charAt(i) == '.') {
            i++; // Skip the dot

            while (i < melExpr.length() && isTokenChar(melExpr.charAt(i))) {
                paramAccessToken.append(melExpr.charAt(i));
                i++;
            }
        }

        String attributeKey = attributeKeyToken.toString();
        String tokenResult = attributeKey.equals("headers")
                ? convertHeaderAccess(ctx, paramAccessToken.toString())
                : convertAttributeAccess(attributeKey, paramAccessToken.toString());
        result.append(tokenResult);
        boolean nilableValue = (attributeKey.equals("queryParams") || attributeKey.equals("headers"))
                && !paramAccessToken.isEmpty();
        if (addToStringCalls && !(nilableValue
                && keepsNil(melExpr.substring(0, startPos - baseToken.length()), melExpr.substring(i)))) {
            result.append(".toString()");
        }

        i--; // Adjust for the next iteration
        return i;
    }

    // Before a default, or as a whole map value, a missing query param or header stays nil. An http:request leaves a
    // nil map value out: Mule leaves out a null header, and listeners read the bare name Mule sends for a null query
    // param as absent.
    private static boolean keepsNil(String before, String after) {
        String prev = before.stripTrailing();
        String next = skipCoercion(after.stripLeading());
        while (prev.endsWith("(") && next.startsWith(")")) {
            prev = prev.substring(0, prev.length() - 1).stripTrailing();
            next = skipCoercion(next.substring(1).stripLeading());
        }
        return DEFAULT_OPERATOR.matcher(next).lookingAt()
                || prev.endsWith(":") && (next.startsWith(",") || next.startsWith("}"));
    }

    // The converter drops a coercion of a whole value, so the value keeps nil as if the coercion were not there
    private static String skipCoercion(String next) {
        int typeStart = "as".length();
        if (!next.startsWith("as") || next.length() > typeStart && isTokenChar(next.charAt(typeStart))) {
            return next;
        }
        return next.substring(readCoercionType(next, typeStart)).stripLeading();
    }

    private static String convertHeaderAccess(Context ctx, String headerName) {
        if (ctx.attributesOrigin != Context.AttributesOrigin.HTTP_LISTENER || headerName.isEmpty()) {
            String reason = "Unsupported attributes.headers access (header: '%s', attributes origin: %s)"
                    .formatted(headerName, ctx.attributesOrigin);
            ctx.logger.logWarn(reason);
            throw new UnsupportedOperationException(reason);
        }
        ctx.addImport(Constants.HTTP_MODULE_IMPORT);
        addGetOptionalHeaderFunction(ctx);
        return "%s(<%s>%s.%s, \"%s\")".formatted(Constants.FUNC_GET_OPTIONAL_HEADER, Constants.HTTP_REQUEST_TYPE,
                Constants.ATTRIBUTES_FIELD_ACCESS, Constants.HTTP_REQUEST_REF, headerName);
    }

    private static void addGetOptionalHeaderFunction(Context ctx) {
        if (ctx.projectCtx.functionExists(Constants.FUNC_GET_OPTIONAL_HEADER)) {
            return;
        }
        ctx.currentFileCtx.balConstructs.commonFunctions.put(Constants.FUNC_GET_OPTIONAL_HEADER,
                new Function(Constants.FUNC_GET_OPTIONAL_HEADER,
                        List.of(new Parameter("req", typeFrom(Constants.HTTP_REQUEST_TYPE)),
                                new Parameter("name", typeFrom("string"))),
                        typeFrom("string?"),
                        List.of(stmtFrom("string|http:HeaderNotFoundError value = req.getHeader(name);"),
                                stmtFrom("return value is string ? value : ();"))));
    }

    private static String convertAttributeAccess(String attributeKey, String paramName) {
        StringBuilder resultantStr = new StringBuilder();
        switch (attributeKey) {
            case "uriParams" -> {
                resultantStr.append(Constants.ATTRIBUTES_FIELD_ACCESS).append(".uriParams");
                if (!paramName.isEmpty()) {
                    resultantStr.append(".get(\"%s\")".formatted(paramName));
                }
            }
            case "queryParams" -> {
                resultantStr.append(Constants.HTTP_REQUEST_ACCESS);
                if (paramName.isEmpty()) {
                    resultantStr.append(".getQueryParams()");
                } else {
                    resultantStr.append(".getQueryParamValue(\"%s\")".formatted(paramName));
                }
            }

            case "method" -> resultantStr.append(Constants.HTTP_REQUEST_ACCESS).append(".method");
            default -> {
                resultantStr.append(Constants.ATTRIBUTES_FIELD_ACCESS).append("[\"%s\"]".formatted(attributeKey));
                if (!paramName.isEmpty()) {
                    resultantStr.append(".").append(ConversionUtils.convertToBalIdentifier(paramName));
                }
            }
        }
        return resultantStr.toString();
    }

    private static void processToken(StringBuilder token, StringBuilder result, boolean addToStringCalls) {
        if (!token.isEmpty()) {
            String tokenStr = token.toString();
            String balStr = convertMuleTokenToBallerina(tokenStr, addToStringCalls);
            result.append(balStr);
            token.setLength(0);
        }
    }

    private static String convertMuleTokenToBallerina(String str, boolean addToStringCalls) {
        String balStr;
         if (str.startsWith("payload.")) {
            balStr = "ctx." + str;
        } else {
            balStr = switch (str) {
                case "payload", "message.payload" -> "ctx.payload";
                case Constants.CORRELATION_ID_REF -> Constants.CORRELATION_ID_FIELD_ACCESS;
                case "message" -> "ctx";
                case "null" -> "()";
                case "error.description" -> "%s.message()".formatted(Constants.ON_FAIL_ERROR_VAR_REF);
                case "as" -> "is"; // TODO: Not supported. This is to format it in a pretty way.
                default -> str;
            };
        }

        return addToStringCalls ? balStr + ".toString()" : balStr;
    }
}
