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
import common.BallerinaModel.Statement.MatchClause;
import common.BallerinaModel.TypeDesc.BallerinaType;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext.UnsupportedEntry;
import synapse.converter.ScopeContext;
import synapse.converter.TypeConverter;
import synapse.converter.bir.BIRConverter;
import synapse.converter.bir.MediatorConverters;
import synapse.converter.bir.mediators.ConditionalBranches.BranchResult;
import synapse.expression.SynapseExpression;
import synapse.model.Synapse.Switch;
import synapse.model.Synapse.SwitchCase;
import synapse.model.Synapse.SynapseNode;
import synapse.model.SynapseType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static synapse.converter.bir.mediators.ConditionalBranches.emitValue;
import static synapse.converter.bir.mediators.ConditionalBranches.escapeXml;
import static synapse.converter.bir.mediators.ConditionalBranches.failingCall;
import static synapse.converter.bir.mediators.ConditionalBranches.origin;
import static synapse.converter.bir.mediators.ConditionalBranches.parseOperand;
import static synapse.converter.bir.mediators.ConditionalBranches.returnAfterRespond;

/**
 * Converts {@code <switch>} into a {@code match} statement, following {@code SwitchMediator#mediate}: the source
 * is read once, the cases are tried in order, the first whose regex matches the whole value runs, and
 * {@code <default>} runs when none does.
 */
public class SwitchConverter implements BIRConverter<ScopeContext> {

    private static final String SOURCE_CATEGORY = "Unsupported switch source";
    private static final String CASE_CATEGORY = "Unsupported switch case";
    private static final String ELEMENT_CATEGORY = "Unsupported switch element";
    private static final String UNSUPPORTED_SOURCE_FUNCTION = "unsupportedSwitchSource";
    private static final String UNSUPPORTED_CASE_FUNCTION = "unsupportedSwitchCase";
    private static final String OPTIONAL_STRING_FUNCTION = "convertToOptionalString";
    private static final String GUARD_VARIABLE = "switchValue";
    private static final String WILDCARD = "_";
    // A regex built only from these characters and '|' matches exactly its alternatives.
    private static final Pattern LITERAL_ALTERNATIVES = Pattern.compile("[^\\\\^$.|?*+()\\[\\]{}]*(\\|[^\\\\^$.|?*+()"
            + "\\[\\]{}]*)*");

    // Ballerina rejects redeclaring a variable in a nested scope, so a switch nested inside another switch's
    // clause names its guard variable after its depth.
    private int depth;

    @Override
    public void convert(SynapseNode node, ScopeContext context) {
        assert node instanceof Switch : "node must be a Switch";
        assert context != null : "context must not be null";
        Switch switchMediator = (Switch) node;
        context.ensureContextAvailable();
        reportIgnored(switchMediator, context);

        // MI runs the default whatever the source is when there are no cases, but still rejects a missing one.
        if (switchMediator.cases().isEmpty()) {
            if (switchMediator.source().filter(value -> !value.isBlank()).isEmpty()) {
                context.statements().add(new Statement.BallerinaStatement(
                        "_ = " + unsupportedSource(switchMediator, context) + ";"));
            }
            switchMediator.defaultMediators().ifPresent(
                    mediators -> MediatorConverters.convertMediators(mediators, context));
            return;
        }

        // Built before the clauses so the TODO comments, if any, precede the match statement.
        Source source = switchMediator.source().filter(value -> !value.isBlank())
                .flatMap(value -> convertSource(value, context))
                .orElseGet(() -> new Source(unsupportedSource(switchMediator, context), false));
        List<Optional<ClauseHead>> heads = clauseHeads(switchMediator.cases(),
                depth == 0 ? GUARD_VARIABLE : GUARD_VARIABLE + depth, source.nullable(), context);

        depth++;
        List<MatchClause> clauses = new ArrayList<>();
        List<BranchResult> results = new ArrayList<>();
        try {
            for (int i = 0; i < heads.size(); i++) {
                List<SynapseNode> mediators = switchMediator.cases().get(i).mediators();
                heads.get(i).ifPresent(head -> {
                    BranchResult result = convertBranch(mediators, context);
                    results.add(result);
                    clauses.add(new MatchClause(head.patterns(), head.guard(), result.body()));
                });
            }
            switchMediator.defaultMediators().ifPresent(mediators -> {
                BranchResult result = convertBranch(mediators, context);
                results.add(result);
                clauses.add(new MatchClause(List.of(WILDCARD), Optional.empty(), result.body()));
            });
        } finally {
            depth--;
        }

        if (switchMediator.defaultMediators().isPresent() && results.stream().allMatch(BranchResult::responded)) {
            context.markResponded();
        } else {
            results.stream().filter(BranchResult::responded)
                    .forEach(result -> result.body().addAll(returnAfterRespond(context)));
        }

        context.statements().add(new Statement.MatchStatement(new BallerinaExpression(source.value()), clauses));
    }

    // MI skips every case when the source is null, i.e. an unset property or an absent header
    // (SwitchMediator.mediate), so such a source stays nil and only the _ clause matches it. A payload XPath
    // that matches no node is "" in MI, as in filter.
    @NotNull
    private static Optional<Source> convertSource(String raw, ScopeContext context) {
        return parseOperand(raw, context).flatMap(parsed -> emitValue(parsed, raw, context).map(value ->
                parsed instanceof SynapseExpression.PropertyExpression
                        ? new Source(requireOptionalString(context) + "(" + value + ")", true)
                        : new Source(TypeConverter.convertAnyData(value, SynapseType.STRING, context.shared()),
                                false)));
    }

    @NotNull
    private static String requireOptionalString(ScopeContext context) {
        context.shared().addConverterFunction(new Function(OPTIONAL_STRING_FUNCTION,
                List.of(new Parameter("value", new BallerinaType("anydata"))), new BallerinaType("string?"),
                List.of(new Statement.BallerinaStatement("return value is () ? () : value.toString();"))));
        return OPTIONAL_STRING_FUNCTION;
    }

    private record Source(String value, boolean nullable) {
    }

    private static void reportIgnored(Switch switchMediator, ScopeContext context) {
        String file = context.shared().currentFile();
        String detail = "MI never executes this child of <switch>: only <case> elements and the first <default> "
                + "are read; manual review required.";
        for (String rawXml : switchMediator.ignored()) {
            context.statements().add(new Statement.Comment(
                    "TODO: Ignored Synapse switch child" + origin(file) + ". " + detail
                            + "\nOriginal Synapse:\n" + rawXml));
            context.shared().reportUnsupported(new UnsupportedEntry(ELEMENT_CATEGORY, "switch", file, detail,
                    rawXml));
        }
    }

    @NotNull
    private static String unsupportedSource(Switch switchMediator, ScopeContext context) {
        String file = context.shared().currentFile();
        String snippet = switchMediator.source()
                .map(source -> "<switch source=\"" + escapeXml(source) + "\"/>").orElse("<switch/>");
        String detail = "The switch source has no Ballerina translation; the generated match fails at runtime "
                + "until it is rewritten manually.";
        context.statements().add(new Statement.Comment(
                "TODO: Unsupported Synapse switch source" + origin(file) + ". " + detail
                        + "\nOriginal Synapse:\n" + snippet));
        context.shared().reportUnsupported(new UnsupportedEntry(SOURCE_CATEGORY, "switch", file, detail, snippet));
        return failingCall(UNSUPPORTED_SOURCE_FUNCTION, "string", "Unsupported switch source", snippet, context);
    }

    // A literal regex becomes constant patterns; a value an earlier constant clause already takes is dropped, as
    // Ballerina rejects an unreachable pattern (MI would never reach it either). A case left with no value at all
    // has no clause.
    @NotNull
    private static List<Optional<ClauseHead>> clauseHeads(List<SwitchCase> cases, String guardVariable,
                                                          boolean nullable, ScopeContext context) {
        Set<String> taken = new HashSet<>();
        List<Optional<ClauseHead>> heads = new ArrayList<>();
        for (SwitchCase switchCase : cases) {
            Optional<String> regex = switchCase.regex();
            Optional<List<String>> literals = regex.filter(value -> LITERAL_ALTERNATIVES.matcher(value).matches())
                    .map(value -> Arrays.stream(value.split("\\|", -1)).distinct().filter(taken::add).toList());
            if (literals.isPresent() && literals.get().isEmpty()) {
                context.statements().add(new Statement.Comment("Unreachable Synapse switch case dropped: earlier "
                        + "cases already match every value of its regex, so MI never runs it.\nOriginal Synapse:\n"
                        + "<case regex=\"" + escapeXml(regex.get()) + "\"/>"));
                heads.add(Optional.empty());
            } else if (literals.isPresent()) {
                heads.add(Optional.of(new ClauseHead(
                        literals.get().stream().map(ConditionalBranches::stringLiteral).toList(), Optional.empty())));
            } else {
                String nilTest = nullable ? guardVariable + " is string && " : "";
                heads.add(Optional.of(regex.flatMap(ConditionalBranches::regexPattern)
                        .map(pattern -> new ClauseHead(List.of("var " + guardVariable), Optional.of(
                                new BallerinaExpression(nilTest + "re `" + pattern + "`.isFullMatch("
                                        + guardVariable + ")"))))
                        .orElseGet(() -> unsupportedCase(switchCase, guardVariable, nilTest, context))));
            }
        }
        return heads;
    }

    @NotNull
    private static ClauseHead unsupportedCase(SwitchCase switchCase, String guardVariable, String nilTest,
                                              ScopeContext context) {
        String file = context.shared().currentFile();
        String snippet = switchCase.regex().map(regex -> "<case regex=\"" + escapeXml(regex) + "\"/>")
                .orElse("<case/>");
        String detail = "The case regex has no Ballerina translation; the generated case fails at runtime when "
                + "reached until it is rewritten manually.";
        context.statements().add(new Statement.Comment(
                "TODO: Unsupported Synapse switch case" + origin(file) + ". " + detail
                        + "\nOriginal Synapse:\n" + snippet));
        context.shared().reportUnsupported(new UnsupportedEntry(CASE_CATEGORY, "switch", file, detail, snippet));
        return new ClauseHead(List.of(nilTest.isEmpty() ? WILDCARD : "var " + guardVariable),
                Optional.of(new BallerinaExpression(nilTest + failingCall(UNSUPPORTED_CASE_FUNCTION, "boolean",
                        "Unsupported switch case", snippet, context))));
    }

    @NotNull
    private static BranchResult convertBranch(List<SynapseNode> mediators, ScopeContext context) {
        return ConditionalBranches.convertBranch(context,
                () -> MediatorConverters.convertMediators(mediators, context));
    }

    private record ClauseHead(List<String> patterns, Optional<Expression> guard) {
    }
}
