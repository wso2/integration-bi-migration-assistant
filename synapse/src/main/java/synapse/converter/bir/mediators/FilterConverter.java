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
import common.BallerinaModel.Expression.BallerinaExpression;
import common.BallerinaModel.Function;
import common.BallerinaModel.Parameter;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TypeDesc.BallerinaType;
import io.ballerina.compiler.syntax.tree.NodeParser;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.SequenceContext;
import synapse.converter.TypeConverter;
import synapse.converter.bir.BIRConverter;
import synapse.converter.bir.MediatorConverters;
import synapse.expression.FilterConditionParser;
import synapse.expression.FilterConditionParser.Condition;
import synapse.expression.SynapseExpression;
import synapse.expression.SynapseExpressionEmitter;
import synapse.expression.SynapseExpressionEmitter.ExpressionEval;
import synapse.expression.SynapseExpressionParser;
import synapse.model.Synapse.Filter;
import synapse.model.Synapse.FilterBranch;
import synapse.model.Synapse.SequenceMediator;
import synapse.model.Synapse.SynapseNode;
import synapse.model.SynapseType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts {@code <filter>} into an {@code if}/{@code else}. The test follows {@code FilterMediator#test}:
 * {@code xpath} wins over {@code source}/{@code regex}, and a regex must match the whole source value.
 */
public class FilterConverter implements BIRConverter<ScopeContext> {

    private static final String CONDITION_CATEGORY = "Unsupported filter condition";
    private static final String ELEMENT_CATEGORY = "Unsupported filter element";
    private static final String UNSUPPORTED_CONDITION_FUNCTION = "unsupportedFilterCondition";
    private static final String RETURN_STATEMENT = "return;";
    private static final String XPATH_STRING_FUNCTION = "xpathStringOrEmpty";
    private static final String XPATH_BOOLEAN_FUNCTION = "xpathBoolean";
    private static final Pattern LEADING_REGEX_FLAGS = Pattern.compile("^\\(\\?([imsx]+)\\)");
    private static final SequenceMediatorConverter SEQUENCE_CONVERTER = new SequenceMediatorConverter();

    @Override
    public void convert(SynapseNode node, ScopeContext context) {
        assert node instanceof Filter : "node must be a Filter";
        assert context != null : "context must not be null";
        Filter filter = (Filter) node;
        context.ensureContextAvailable();
        reportIgnored(filter, context);

        // Built before the branches so its TODO comment, if any, precedes the if statement.
        String condition = convertCondition(filter, context).orElseGet(() -> unsupportedCondition(filter, context));
        BranchResult thenResult = convertBranch(Optional.of(filter.thenBranch()), context);
        BranchResult elseResult = convertBranch(filter.elseBranch(), context);
        if (thenResult.responded() && elseResult.responded()) {
            context.markResponded();
        } else if (thenResult.responded()) {
            thenResult.body().addAll(returnAfterRespond(context));
        } else if (elseResult.responded()) {
            elseResult.body().addAll(returnAfterRespond(context));
        }
        context.statements().add(new Statement.IfElseStatement(new BallerinaExpression(condition),
                thenResult.body(), List.of(), elseResult.body()));
    }

    private static void reportIgnored(Filter filter, ScopeContext context) {
        String file = context.shared().currentFile();
        String detail = "MI never executes this child of <filter>: mediators next to a <then> or inside a "
                + "<then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at "
                + "deploy time; manual review required.";
        for (String rawXml : filter.ignored()) {
            context.statements().add(new Statement.Comment(
                    "TODO: Ignored Synapse filter child" + origin(file) + ". " + detail
                            + "\nOriginal Synapse:\n" + rawXml));
            context.shared().reportUnsupported(new UnsupportedEntry(ELEMENT_CATEGORY, "filter", file, detail,
                    rawXml));
        }
    }

    @NotNull
    private static String origin(String file) {
        return file.isEmpty() ? "" : " (from " + file + ")";
    }

    @NotNull
    private static Optional<String> convertCondition(Filter filter, ScopeContext context) {
        if (filter.xpath().isPresent()) {
            String xpath = filter.xpath().get();
            return xpath.isBlank() ? Optional.empty()
                    : FilterConditionParser.parse(xpath).flatMap(parsed -> emitCondition(parsed, context));
        }
        if (filter.source().isEmpty() || filter.regex().isEmpty() || filter.source().get().isBlank()
                || filter.regex().get().isBlank()) {
            return Optional.empty();
        }
        return convertRegexCondition(filter.source().get(), filter.regex().get(), context);
    }

    // A backtick or "${" would end or interpolate the regex template, so such patterns are left unsupported.
    @NotNull
    private static Optional<String> convertRegexCondition(String source, String regex, ScopeContext context) {
        if (regex.contains("`") || regex.contains("${")) {
            return Optional.empty();
        }
        return ballerinaRegex(regex).flatMap(pattern -> parseOperand(source, context)
                .flatMap(parsed -> emitValue(parsed, source, context))
                .map(value -> "re `" + pattern + "`.isFullMatch("
                        + TypeConverter.convertAnyData(value, SynapseType.STRING, context.shared()) + ")"));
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
    private static Optional<SynapseExpression> parseOperand(String raw, ScopeContext context) {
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
    private static Optional<String> emitValue(SynapseExpression parsed, String raw, ScopeContext context) {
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

    // A regex source is read as a string: xmldata:transform fails for an absent node (and for several matching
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
    private static String unlessUnset(SynapseExpression.XPathExpression xpath, String noNode, String value) {
        return SynapseExpressionEmitter.xpathRoot(xpath)
                .map(root -> "(" + root + " is () ? " + noNode + " : " + value + ")").orElse(value);
    }

    @NotNull
    private static Optional<String> emitCondition(Condition condition, ScopeContext context) {
        return switch (condition) {
            case Condition.Compare compare -> emitTest(compare.operand(),
                    path -> path + (compare.equals() ? " = " : " != ") + xpathLiteral(compare.literal()),
                    value -> TypeConverter.convertAnyData(value, SynapseType.STRING, context.shared())
                            + (compare.equals() ? " == " : " != ") + stringLiteral(compare.literal()),
                    context);
            case Condition.Truthy truthy -> emitTest(truthy.operand(), path -> "boolean(" + path + ")",
                    value -> requireXPathBoolean(context) + "(" + value + ")", context);
            case Condition.Constant constant -> Optional.of(Boolean.toString(constant.value()));
            case Condition.Not not -> emitCondition(not.condition(), context).map(inner -> "!(" + inner + ")");
            case Condition.Binary binary -> emitOperandOf(binary, binary.left(), context).flatMap(left ->
                    emitOperandOf(binary, binary.right(), context).map(right ->
                            left + (binary.and() ? " && " : " || ") + right));
        };
    }

    @NotNull
    private static String xpathLiteral(String value) {
        return value.contains("'") ? "\"" + value + "\"" : "'" + value + "'";
    }

    @NotNull
    private static String stringLiteral(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\r", "\\r") + "\"";
    }

    // XPath boolean(): a boolean as is, a number when non-zero, anything else when its string is non-empty.
    @NotNull
    private static String requireXPathBoolean(ScopeContext context) {
        context.shared().addConverterFunction(new Function(XPATH_BOOLEAN_FUNCTION,
                List.of(new Parameter("value", new BallerinaType("anydata"))), new BallerinaType("boolean"),
                List.of(new Statement.BallerinaStatement("if value is boolean { return value; }"),
                        new Statement.BallerinaStatement("if value is int { return value != 0; }"),
                        new Statement.BallerinaStatement(
                                "if value is float { return value != 0.0 && !value.isNaN(); }"),
                        new Statement.BallerinaStatement("return value.toString() != \"\";"))));
        return XPATH_BOOLEAN_FUNCTION;
    }

    @NotNull
    private static Optional<String> emitOperandOf(Condition.Binary parent, Condition child, ScopeContext context) {
        return emitCondition(child, context).map(value ->
                child instanceof Condition.Binary binary && binary.and() != parent.and() ? "(" + value + ")" : value);
    }

    // An XPath operand is tested by one boolean XPath, which keeps XPath 1.0 semantics: '=' holds when any
    // matching node equals the text, boolean() means a node exists, and an absent node fails both '=' and '!='.
    @NotNull
    private static Optional<String> emitTest(String operand, UnaryOperator<String> xpathTest,
                                             UnaryOperator<String> valueTest, ScopeContext context) {
        return parseOperand(operand, context).flatMap(parsed ->
                parsed instanceof SynapseExpression.XPathExpression xpath
                        ? emitXPathTest(xpath, xpathTest.apply(xpath.xpath()), operand, context)
                        : emitValue(parsed, operand, context).map(valueTest));
    }

    // A backtick or "${" would end or interpolate the XPath template.
    @NotNull
    private static Optional<String> emitXPathTest(SynapseExpression.XPathExpression xpath, String test, String raw,
                                                  ScopeContext context) {
        if (test.contains("`") || test.contains("${")) {
            return Optional.empty();
        }
        ExpressionEval result = SynapseExpressionEmitter.emitXPath(xpath, test, "boolean", raw);
        if (result.warning().isPresent()) {
            return Optional.empty();
        }
        context.importStatements().add(SynapseExpressionEmitter.XML_DATA_IMPORT);
        TypeConverter.requireConvertToXml(context.shared());
        return Optional.of(unlessUnset(xpath, "false", result.value().toString()));
    }

    @NotNull
    private static String unsupportedCondition(Filter filter, ScopeContext context) {
        String file = context.shared().currentFile();
        String snippet = conditionSnippet(filter);
        String detail = "The filter condition has no Ballerina translation; the generated condition fails at "
                + "runtime until it is rewritten manually.";
        context.statements().add(new Statement.Comment(
                "TODO: Unsupported Synapse filter condition" + origin(file) + ". " + detail
                        + "\nOriginal Synapse:\n" + snippet));
        context.shared().reportUnsupported(new UnsupportedEntry(CONDITION_CATEGORY, "filter", file, detail, snippet));
        context.shared().addConverterFunction(new Function(UNSUPPORTED_CONDITION_FUNCTION,
                List.of(new Parameter("condition", new BallerinaType("string"))),
                new BallerinaType("boolean|error"),
                List.of(new Statement.BallerinaStatement(
                        "return error(\"Unsupported filter condition: \" + condition);"))));
        return "check " + UNSUPPORTED_CONDITION_FUNCTION + "(" + stringLiteral(snippet) + ")";
    }

    @NotNull
    private static String conditionSnippet(Filter filter) {
        StringBuilder snippet = new StringBuilder("<filter");
        filter.xpath().ifPresent(xpath -> snippet.append(" xpath=\"").append(escapeXml(xpath)).append('"'));
        filter.source().ifPresent(source -> snippet.append(" source=\"").append(escapeXml(source)).append('"'));
        filter.regex().ifPresent(regex -> snippet.append(" regex=\"").append(escapeXml(regex)).append('"'));
        return snippet.append("/>").toString();
    }

    @NotNull
    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }

    // Converts the branch into the shared scope and then moves the new statements out into the
    // branch body; each branch starts un-responded.
    @NotNull
    private static BranchResult convertBranch(Optional<FilterBranch> branch, ScopeContext context) {
        if (branch.isEmpty()) {
            return new BranchResult(new ArrayList<>(), false);
        }
        context.setResponded(false);
        List<Statement> statements = context.statements();
        int start = statements.size();
        branch.get().sequenceKey().ifPresentOrElse(
                key -> SEQUENCE_CONVERTER.convert(new SequenceMediator(key), context),
                () -> MediatorConverters.convertMediators(branch.get().mediators(), context));
        List<Statement> added = statements.subList(start, statements.size());
        List<Statement> body = new ArrayList<>(added);
        added.clear();
        boolean responded = context.isResponded();
        context.setResponded(false);
        return new BranchResult(body, responded);
    }

    private record BranchResult(List<Statement> body, boolean responded) {
    }

    // A sequence's return doesn't end its caller's flow, so it sets ctx.responded for the caller to check.
    @NotNull
    private static List<Statement> returnAfterRespond(ScopeContext context) {
        if (!(context instanceof SequenceContext)) {
            return List.of(new Statement.BallerinaStatement(RETURN_STATEMENT));
        }
        context.shared().useRespondedFlag();
        return List.of(new Statement.BallerinaStatement("ctx." + ConversionContext.RESPONDED_FIELD + " = true;"),
                new Statement.BallerinaStatement(RETURN_STATEMENT));
    }
}
