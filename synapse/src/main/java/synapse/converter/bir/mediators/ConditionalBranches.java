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

import common.BallerinaModel.Expression;
import common.BallerinaModel.Function;
import common.BallerinaModel.Parameter;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TypeDesc.BallerinaType;
import io.ballerina.compiler.syntax.tree.NodeParser;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext;
import synapse.converter.ScopeContext;
import synapse.converter.SequenceContext;
import synapse.converter.TypeConverter;
import synapse.expression.SynapseExpression;
import synapse.expression.SynapseExpressionEmitter;
import synapse.expression.SynapseExpressionEmitter.ExpressionEval;
import synapse.expression.SynapseExpressionParser;
import synapse.model.SynapseType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pieces shared by the branching mediators ({@code <filter>}, {@code <switch>}): reading a {@code source} the way
 * MI's {@code stringValueOf} does, translating a Java regex, and converting a branch into its own statement list.
 */
final class ConditionalBranches {

    private static final String RETURN_STATEMENT = "return;";
    private static final String XPATH_STRING_FUNCTION = "xpathStringOrEmpty";
    private static final Pattern LEADING_REGEX_FLAGS = Pattern.compile("^\\(\\?([imsx]+)\\)");

    private ConditionalBranches() {
    }

    @NotNull
    static String origin(String file) {
        return file.isEmpty() ? "" : " (from " + file + ")";
    }

    // The source as a Ballerina string, as MI's stringValueOf reads it; empty when it has no translation.
    @NotNull
    static Optional<String> stringValue(String source, ScopeContext context) {
        return parseOperand(source, context).flatMap(parsed -> emitValue(parsed, source, context))
                .map(value -> TypeConverter.convertAnyData(value, SynapseType.STRING, context.shared()));
    }

    // A backtick or "${" would end or interpolate the regex template, so such patterns are left unsupported.
    @NotNull
    static Optional<String> regexPattern(String regex) {
        if (regex.contains("`") || regex.contains("${")) {
            return Optional.empty();
        }
        return ballerinaRegex(regex);
    }

    // Ballerina writes Java's leading (?i) as (?i:...); any other pattern Ballerina can't parse is unsupported.
    @NotNull
    private static Optional<String> ballerinaRegex(String regex) {
        Matcher flags = LEADING_REGEX_FLAGS.matcher(regex);
        String pattern = flags.find() ? "(?" + flags.group(1) + ":" + regex.substring(flags.end()) + ")" : regex;
        return NodeParser.parseExpression("re `" + pattern + "`").hasDiagnostics() ? Optional.empty()
                : Optional.of(pattern);
    }

    @NotNull
    static Optional<SynapseExpression> parseOperand(String raw, ScopeContext context) {
        SynapseExpression parsed = SynapseExpressionParser.parse(raw, false,
                context.shared().availableDefaultScopeProperties());
        if (parsed instanceof SynapseExpression.Literal || parsed instanceof SynapseExpression.UnsupportedCall) {
            return Optional.empty();
        }
        defaultScopePropertyName(parsed).filter(name -> !context.shared().availableDefaultScopeProperties()
                .contains(name)).ifPresent(name -> context.shared().addProperty(name, "string", "default"));
        return Optional.of(parsed);
    }

    // A $ctx: property read before any <property> sets it, e.g. one a caller of this sequence sets (callees
    // are converted first), still needs a field in the generated Variables record to compile.
    @NotNull
    private static Optional<String> defaultScopePropertyName(SynapseExpression parsed) {
        return switch (parsed) {
            case SynapseExpression.PropertyExpression property when "ctx".equalsIgnoreCase(property.scope()) ->
                    Optional.of(property.propertyName());
            case SynapseExpression.XPathExpression xpath when "ctx".equalsIgnoreCase(xpath.scope())
                    && !xpath.propertyName().isEmpty() -> Optional.of(xpath.propertyName());
            default -> Optional.empty();
        };
    }

    // Emits the operand's anydata value; an unset property is (), which stringifies to "" as in XPath.
    @NotNull
    static Optional<String> emitValue(SynapseExpression parsed, String raw, ScopeContext context) {
        ExpressionEval result = SynapseExpressionEmitter.emit(parsed, raw);
        if (result.warning().isPresent()) {
            return Optional.empty();
        }
        if (!result.requiresXmlData()) {
            return Optional.of(result.value().toString());
        }
        context.importStatements().add(SynapseExpressionEmitter.XML_DATA_IMPORT);
        TypeConverter.requireConvertToXml(context.shared());
        String value = requireXPathString(context) + "(" + uncheckedXPath(result.value()) + ")";
        return Optional.of(parsed instanceof SynapseExpression.XPathExpression xpath
                ? unlessUnset(xpath, "\"\"", value) : value);
    }

    // A source is read as a string: xmldata:transform fails for an absent node (and for several matching
    // nodes), where MI's stringValueOf yields "", so the transform is passed unchecked to a helper mapping the
    // error to "".
    @NotNull
    private static String uncheckedXPath(Expression value) {
        return value instanceof Expression.Check check ? check.callExpr().toString() : value.toString();
    }

    @NotNull
    private static String requireXPathString(ScopeContext context) {
        context.shared().addConverterFunction(new Function(XPATH_STRING_FUNCTION,
                List.of(new Parameter("value", new BallerinaType("string|error"))), new BallerinaType("string"),
                List.of(new Statement.BallerinaStatement("return value is string ? value : \"\";"))));
        return XPATH_STRING_FUNCTION;
    }

    // An unset property (or an empty payload) is (), which convertToXml rejects; MI's XPath finds no node.
    @NotNull
    static String unlessUnset(SynapseExpression.XPathExpression xpath, String noNode, String value) {
        return SynapseExpressionEmitter.xpathRoot(xpath)
                .map(root -> "(" + root + " is () ? " + noNode + " : " + value + ")").orElse(value);
    }

    @NotNull
    static String stringLiteral(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\r", "\\r") + "\"";
    }

    @NotNull
    static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }

    // A call that fails at runtime in place of a condition or value that has no translation.
    @NotNull
    static String failingCall(String functionName, String returnType, String message, String snippet,
                              ScopeContext context) {
        context.shared().addConverterFunction(new Function(functionName,
                List.of(new Parameter("condition", new BallerinaType("string"))),
                new BallerinaType(returnType + "|error"),
                List.of(new Statement.BallerinaStatement("return error(\"" + message + ": \" + condition);"))));
        return "check " + functionName + "(" + stringLiteral(snippet) + ")";
    }

    // Runs the branch conversion into the shared scope and then moves the new statements out into the
    // branch body; each branch starts un-responded.
    @NotNull
    static BranchResult convertBranch(ScopeContext context, Runnable conversion) {
        context.setResponded(false);
        List<Statement> statements = context.statements();
        int start = statements.size();
        conversion.run();
        List<Statement> added = statements.subList(start, statements.size());
        List<Statement> body = new ArrayList<>(added);
        added.clear();
        boolean responded = context.isResponded();
        context.setResponded(false);
        return new BranchResult(body, responded);
    }

    record BranchResult(List<Statement> body, boolean responded) {
    }

    // A sequence's return doesn't end its caller's flow, so it sets ctx.responded for the caller to check.
    @NotNull
    static List<Statement> returnAfterRespond(ScopeContext context) {
        if (!(context instanceof SequenceContext)) {
            return List.of(new Statement.BallerinaStatement(RETURN_STATEMENT));
        }
        context.shared().useRespondedFlag();
        return List.of(new Statement.BallerinaStatement("ctx." + ConversionContext.RESPONDED_FIELD + " = true;"),
                new Statement.BallerinaStatement(RETURN_STATEMENT));
    }
}
