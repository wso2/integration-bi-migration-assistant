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
import common.BallerinaModel.Function;
import common.BallerinaModel.Parameter;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TypeDesc.BallerinaType;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.TypeConverter;
import synapse.converter.bir.BIRConverter;
import synapse.converter.bir.MediatorConverters;
import synapse.converter.bir.mediators.ConditionalBranches.BranchResult;
import synapse.expression.FilterConditionParser;
import synapse.expression.FilterConditionParser.Condition;
import synapse.expression.SynapseExpression;
import synapse.expression.SynapseExpressionEmitter;
import synapse.expression.SynapseExpressionEmitter.ExpressionEval;
import synapse.model.Synapse.Filter;
import synapse.model.Synapse.FilterBranch;
import synapse.model.Synapse.SequenceMediator;
import synapse.model.Synapse.SynapseNode;
import synapse.model.SynapseType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

import static synapse.converter.bir.mediators.ConditionalBranches.emitValue;
import static synapse.converter.bir.mediators.ConditionalBranches.escapeXml;
import static synapse.converter.bir.mediators.ConditionalBranches.failingCall;
import static synapse.converter.bir.mediators.ConditionalBranches.origin;
import static synapse.converter.bir.mediators.ConditionalBranches.parseOperand;
import static synapse.converter.bir.mediators.ConditionalBranches.regexPattern;
import static synapse.converter.bir.mediators.ConditionalBranches.returnAfterRespond;
import static synapse.converter.bir.mediators.ConditionalBranches.stringLiteral;
import static synapse.converter.bir.mediators.ConditionalBranches.stringValue;
import static synapse.converter.bir.mediators.ConditionalBranches.unlessUnset;

/**
 * Converts {@code <filter>} into an {@code if}/{@code else}. The test follows {@code FilterMediator#test}:
 * {@code xpath} wins over {@code source}/{@code regex}, and a regex must match the whole source value.
 */
public class FilterConverter implements BIRConverter<ScopeContext> {

    private static final String CONDITION_CATEGORY = "Unsupported filter condition";
    private static final String ELEMENT_CATEGORY = "Unsupported filter element";
    private static final String UNSUPPORTED_CONDITION_FUNCTION = "unsupportedFilterCondition";
    private static final String XPATH_BOOLEAN_FUNCTION = "xpathBoolean";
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

    @NotNull
    private static Optional<String> convertRegexCondition(String source, String regex, ScopeContext context) {
        return regexPattern(regex).flatMap(pattern -> stringValue(source, context)
                .map(value -> "re `" + pattern + "`.isFullMatch(" + value + ")"));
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
        return failingCall(UNSUPPORTED_CONDITION_FUNCTION, "boolean", "Unsupported filter condition", snippet,
                context);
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
    private static BranchResult convertBranch(Optional<FilterBranch> branch, ScopeContext context) {
        if (branch.isEmpty()) {
            return new BranchResult(new ArrayList<>(), false);
        }
        return ConditionalBranches.convertBranch(context, () -> branch.get().sequenceKey().ifPresentOrElse(
                key -> SEQUENCE_CONVERTER.convert(new SequenceMediator(key), context),
                () -> MediatorConverters.convertMediators(branch.get().mediators(), context)));
    }
}
