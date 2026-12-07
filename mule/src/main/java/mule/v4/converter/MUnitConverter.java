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
 *  KIND, either express or implied. See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package mule.v4.converter;

import common.BallerinaModel.Import;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TextDocument;
import mule.common.MUnitModel.AssertEquals;
import mule.common.MUnitModel.AssertNotNull;
import mule.common.MUnitModel.AssertThat;
import mule.common.MUnitModel.Fail;
import mule.common.MUnitModel.LifecycleBlock;
import mule.common.MUnitModel.MUnitRecord;
import mule.common.MUnitModel.MUnitTest;
import mule.common.MUnitModel.MockWhen;
import mule.common.MUnitModel.SetEvent;
import mule.common.MUnitModel.SetEventVariable;
import mule.common.MUnitModel.TestSuite;
import mule.common.MUnitModel.UnsupportedMUnitBlock;
import mule.common.MUnitModel.VerifyCall;
import mule.v4.Constants;
import mule.v4.Context;
import mule.v4.ConversionUtils;
import mule.v4.model.MUnitModelV4.MuleProcessorRef;
import mule.v4.model.MuleModel.HttpRequest;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static common.ConversionUtils.stmtFrom;

public class MUnitConverter {

    private static final Import TEST_MODULE_IMPORT = new Import("ballerina", "test");
    private static final String TEST_ANNOTATION_PREFIX = "@test:";
    private static final String TODO_MOCK_DESC =
            "MUNIT MOCK — MANUAL CONVERSION REQUIRED.";
    private static final String TODO_VERIFY_DESC =
            "MUNIT VERIFY-CALL — MANUAL CONVERSION REQUIRED.";
    private static final String TODO_ASSERT_THAT_DESC =
            "MUNIT ASSERT-THAT — MANUAL CONVERSION MAY BE REQUIRED.";
    private static final String TODO_UNSUPPORTED_DESC =
            "UNSUPPORTED MUNIT BLOCK ENCOUNTERED. MANUAL CONVERSION REQUIRED.";
    private static final String ATTRIBUTES_STATUS_CODE = "attributes.statusCode";
    private static final Pattern CONTEXT_REFERENCE_PATTERN =
            Pattern.compile("\\b" + Constants.CONTEXT_REFERENCE + "\\b");
    private static final Pattern STRING_LITERAL_PATTERN = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");

    @NotNull
    public static TextDocument convertTestSuite(Context ctx, String balFileName, TestSuite testSuite) {
        assert ctx != null && testSuite != null;

        Set<Import> imports = new LinkedHashSet<>();
        imports.add(TEST_MODULE_IMPORT);

        List<String> intrinsics = new ArrayList<>();
        Set<String> functionNames = new HashSet<>();

        testSuite.beforeSuite().ifPresent(block ->
                intrinsics.add(buildAnnotatedFunction(ctx, imports, functionNames, block, "@test:BeforeSuite")));
        testSuite.afterSuite().ifPresent(block ->
                intrinsics.add(buildAnnotatedFunction(ctx, imports, functionNames, block, "@test:AfterSuite")));
        testSuite.beforeTest().ifPresent(block ->
                intrinsics.add(buildAnnotatedFunction(ctx, imports, functionNames, block, "@test:BeforeEach")));
        testSuite.afterTest().ifPresent(block ->
                intrinsics.add(buildAnnotatedFunction(ctx, imports, functionNames, block, "@test:AfterEach")));

        for (MUnitTest test : testSuite.tests()) {
            intrinsics.add(buildTestFunction(ctx, imports, functionNames, test));
        }

        imports.addAll(ctx.currentFileCtx.balConstructs.imports);

        return new TextDocument(
                balFileName,
                new ArrayList<>(imports),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                intrinsics,
                Collections.emptyList());
    }

    private static String buildTestFunction(Context ctx, Set<Import> imports, Set<String> functionNames,
                                            MUnitTest test) {
        resetAttributesOrigin(ctx);
        List<String> bodyLines = new ArrayList<>();

        if (!test.description().isEmpty()) {
            bodyLines.add("    // Test: " + test.description());
        }

        test.expectedErrorType().ifPresent(errorType ->
                bodyLines.add("    // TODO: This test expects error type \"%s\". ".formatted(errorType)
                        + "Wrap execution in do/on-fail or use test:Config assertion."));

        if (!test.behavior().isEmpty()) {
            bodyLines.add("    // Behavior (Setup)");
            bodyLines.addAll(convertMUnitRecordsToLines(ctx, imports, test.behavior()));
        }
        if (!test.execution().isEmpty()) {
            bodyLines.add("    // Execution (Act)");
            bodyLines.addAll(convertMUnitRecordsToLines(ctx, imports, test.execution()));
        }
        if (!test.validation().isEmpty()) {
            bodyLines.add("    // Validation (Assert)");
            bodyLines.addAll(convertMUnitRecordsToLines(ctx, imports, test.validation()));
        }
        declareContextIfUsed(ctx, bodyLines);

        StringBuilder sb = new StringBuilder();
        sb.append("@test:Config {}\n");
        sb.append("function ").append(uniqueFunctionName(test.name(), "test", functionNames))
                .append("() returns error? {\n");
        for (String line : bodyLines) {
            sb.append(line).append("\n");
        }
        sb.append("}");
        return sb.toString();
    }

    private static String buildAnnotatedFunction(Context ctx, Set<Import> imports, Set<String> functionNames,
                                                 LifecycleBlock block, String annotation) {
        resetAttributesOrigin(ctx);
        List<String> bodyLines = convertMUnitRecordsToLines(ctx, imports, block.processors());
        declareContextIfUsed(ctx, bodyLines);
        String funcName = uniqueFunctionName(block.name(),
                common.ConversionUtils.lowerFirst(annotation.substring(TEST_ANNOTATION_PREFIX.length())),
                functionNames);

        StringBuilder sb = new StringBuilder();
        sb.append(annotation).append("\n");
        sb.append("function ").append(funcName).append("() returns error? {\n");
        for (String line : bodyLines) {
            sb.append(line).append("\n");
        }
        sb.append("}");
        return sb.toString();
    }

    // Each test function starts a new Mule event, so attributes set by an earlier test's request do not carry over
    private static void resetAttributesOrigin(Context ctx) {
        ctx.attributesOrigin = Context.AttributesOrigin.UNKNOWN;
        ctx.httpRequestResponseVar = Optional.empty();
    }

    // A test function has no Context parameter, so the converted processors and assertions need a local one; the
    // Attributes record has only optional and defaulted fields, so an empty one satisfies its required field.
    private static void declareContextIfUsed(Context ctx, List<String> bodyLines) {
        if (bodyLines.stream()
                .filter(line -> !line.trim().startsWith("//"))
                .noneMatch(line -> CONTEXT_REFERENCE_PATTERN.matcher(
                        STRING_LITERAL_PATTERN.matcher(line).replaceAll("")).find())) {
            return;
        }
        bodyLines.addFirst("    %s %s = %s;".formatted(Constants.CONTEXT_RECORD_TYPE, Constants.CONTEXT_REFERENCE,
                ctx.projectCtx.attributes.isEmpty() ? "{}" : "{%s: {}}".formatted(Constants.ATTRIBUTES_REF)));
    }

    // Names that differ only in punctuation or in the case of their first letter map to the same identifier, and a
    // name made only of punctuation maps to none, so the function falls back to a name derived from its role.
    private static String uniqueFunctionName(String muleName, String fallbackName, Set<String> functionNames) {
        String camelCaseName = common.ConversionUtils.convertToCamelCaseIdentifier(muleName);
        String baseName = camelCaseName.isEmpty() ? fallbackName : camelCaseName;
        String funcName = baseName;
        for (int suffix = 2; !functionNames.add(funcName); suffix++) {
            funcName = baseName + suffix;
        }
        return funcName;
    }

    private static List<String> convertMUnitRecordsToLines(Context ctx, Set<Import> imports,
                                                           List<MUnitRecord> records) {
        List<String> lines = new ArrayList<>();
        for (MUnitRecord record : records) {
            lines.addAll(convertMUnitRecordToLines(ctx, imports, record));
        }
        return lines;
    }

    private static List<String> convertMUnitRecordToLines(Context ctx, Set<Import> imports, MUnitRecord record) {
        return switch (record) {
            case MockWhen mockWhen -> wrapAsBodyLines(convertMockWhen(mockWhen));
            case AssertEquals assertEqual -> wrapAsBodyLines(convertAssertEquals(ctx, assertEqual));
            case AssertThat assertThat -> wrapAsBodyLines(convertAssertThat(ctx, assertThat));
            case AssertNotNull assertNotNull -> wrapAsBodyLines(convertAssertNotNull(ctx, assertNotNull));
            case Fail fail -> wrapAsBodyLines(convertFail(fail));
            case SetEvent setEvent -> wrapAsBodyLines(convertSetEvent(ctx, setEvent));
            case VerifyCall verifyCall -> wrapAsBodyLines(convertVerifyCall(verifyCall));
            case MuleProcessorRef processorRef -> wrapAsBodyLines(convertMuleProcessor(ctx, processorRef));
            case UnsupportedMUnitBlock unsupported -> wrapAsBodyLines(convertUnsupportedMUnitBlock(unsupported));
            default -> List.of("    // TODO: unsupported MUnit element: " + record.kind());
        };
    }

    private static List<String> wrapAsBodyLines(List<Statement> statements) {
        List<String> lines = new ArrayList<>();
        for (Statement stmt : statements) {
            for (String line : stmt.toString().trim().split("\n")) {
                lines.add("    " + line);
            }
        }
        return lines;
    }

    private static List<Statement> convertMockWhen(MockWhen mockWhen) {
        StringBuilder xmlReconstructed = new StringBuilder();
        xmlReconstructed.append("<munit-tools:mock-when processor=\"%s\"".formatted(mockWhen.processor()));
        mockWhen.docName().ifPresent(dn -> xmlReconstructed.append(" doc:name=\"%s\"".formatted(dn)));
        xmlReconstructed.append(">\n");

        if (!mockWhen.withAttributes().isEmpty()) {
            xmlReconstructed.append("    <munit-tools:with-attributes>\n");
            for (var attr : mockWhen.withAttributes()) {
                xmlReconstructed.append(
                        "        <munit-tools:with-attribute attributeName=\"%s\" whereValue=\"%s\"/>\n"
                                .formatted(attr.attributeName(), attr.whereValue()));
            }
            xmlReconstructed.append("    </munit-tools:with-attributes>\n");
        }

        mockWhen.thenReturn().ifPresent(thenReturn -> {
            xmlReconstructed.append("    <munit-tools:then-return>\n");
            thenReturn.payload().ifPresent(payload -> {
                xmlReconstructed.append("        <munit-tools:payload value='%s'".formatted(payload.value()));
                payload.mediaType().ifPresent(mt -> xmlReconstructed.append(" mediaType=\"%s\"".formatted(mt)));
                xmlReconstructed.append("/>\n");
            });
            for (var variable : thenReturn.variables()) {
                xmlReconstructed.append("        <munit-tools:variable key=\"%s\" value='%s'"
                        .formatted(variable.key(), variable.value()));
                variable.mediaType().ifPresent(mt -> xmlReconstructed.append(" mediaType=\"%s\"".formatted(mt)));
                xmlReconstructed.append("/>\n");
            }
            xmlReconstructed.append("    </munit-tools:then-return>\n");
        });

        xmlReconstructed.append("</munit-tools:mock-when>");
        return List.of(stmtFrom(
                ConversionUtils.wrapElementInTodoComment(xmlReconstructed.toString(), TODO_MOCK_DESC)));
    }

    private static List<Statement> convertAssertEquals(Context ctx, AssertEquals assertEqual) {
        String actual = convertMUnitExpression(ctx, assertEqual.actual());
        String expected = convertMUnitExpression(ctx, assertEqual.expected());
        return List.of(stmtFrom("test:assertEquals(%s, %s);".formatted(actual, expected)));
    }

    private static List<Statement> convertAssertThat(Context ctx, AssertThat assertThat) {
        String expression = convertMUnitExpression(ctx, assertThat.expression());

        if (assertThat.is().contains("notNullValue()")) {
            return List.of(stmtFrom("test:assertNotEquals(%s, ());".formatted(expression)));
        }
        if (assertThat.is().contains("nullValue()")) {
            return List.of(stmtFrom("test:assertEquals(%s, ());".formatted(expression)));
        }
        if (assertThat.is().contains("equalTo(")) {
            String innerValue = extractMatcherArgument(assertThat.is(), "equalTo");
            String converted = innerValue.startsWith("#[") ? convertMUnitExpression(ctx, innerValue)
                    : convertInnerExpression(ctx, innerValue);
            return List.of(stmtFrom("test:assertEquals(%s, %s);".formatted(expression, converted)));
        }
        if (assertThat.is().equals("true")) {
            return List.of(stmtFrom("test:assertTrue(%s);".formatted(expression)));
        }

        List<Statement> result = new ArrayList<>();
        result.add(stmtFrom(ConversionUtils.wrapElementInTodoComment(
                "<munit-tools:assert-that expression=\"%s\" is=\"%s\"/>"
                        .formatted(assertThat.expression(), assertThat.is()),
                TODO_ASSERT_THAT_DESC)));
        return result;
    }

    private static List<Statement> convertAssertNotNull(Context ctx, AssertNotNull assertNotNull) {
        String expression = convertMUnitExpression(ctx, assertNotNull.expression());
        return List.of(stmtFrom("test:assertNotEquals(%s, ());".formatted(expression)));
    }

    private static List<Statement> convertFail(Fail fail) {
        String message = fail.message().map(m -> "\"" + escapeBalString(m) + "\"")
                .orElse("\"Test explicitly failed\"");
        return List.of(stmtFrom("test:assertFail(%s);".formatted(message)));
    }

    private static String escapeBalString(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static List<Statement> convertSetEvent(Context ctx, SetEvent setEvent) {
        List<Statement> statements = new ArrayList<>();

        setEvent.payload().ifPresent(payload -> {
            String converted = convertMUnitExpression(ctx, payload);
            statements.add(stmtFrom("ctx.payload = %s;".formatted(converted)));
        });

        for (SetEventVariable variable : setEvent.variables()) {
            String value = convertMUnitExpression(ctx, variable.value());
            String key = ConversionUtils.convertToBalIdentifier(variable.key());
            statements.add(stmtFrom("ctx.vars.%s = %s;".formatted(key, value)));
        }

        return statements;
    }

    private static List<Statement> convertVerifyCall(VerifyCall verifyCall) {
        StringBuilder xmlReconstructed = new StringBuilder();
        xmlReconstructed.append("<munit-tools:verify-call processor=\"%s\"".formatted(verifyCall.processor()));
        verifyCall.docName().ifPresent(dn -> xmlReconstructed.append(" doc:name=\"%s\"".formatted(dn)));
        verifyCall.times().ifPresent(t -> xmlReconstructed.append(" times=\"%s\"".formatted(t)));
        verifyCall.atLeast().ifPresent(al -> xmlReconstructed.append(" atLeast=\"%s\"".formatted(al)));
        verifyCall.atMost().ifPresent(am -> xmlReconstructed.append(" atMost=\"%s\"".formatted(am)));
        xmlReconstructed.append("/>");
        return List.of(stmtFrom(
                ConversionUtils.wrapElementInTodoComment(xmlReconstructed.toString(), TODO_VERIFY_DESC)));
    }

    private static List<Statement> convertMuleProcessor(Context ctx, MuleProcessorRef processorRef) {
        List<Statement> statements =
                MuleConfigConverter.convertTopLevelMuleBlocks(ctx, List.of(processorRef.muleRecord()));
        // Only a request that is itself a step of the test binds its response in the test function's scope; one
        // nested in a scope, or any later step such as a flow-ref, leaves attributes the test cannot name
        if (!(processorRef.muleRecord() instanceof HttpRequest)) {
            ctx.httpRequestResponseVar = Optional.empty();
        }
        return statements;
    }

    private static List<Statement> convertUnsupportedMUnitBlock(UnsupportedMUnitBlock unsupported) {
        return List.of(stmtFrom(
                ConversionUtils.wrapElementInTodoComment(unsupported.xmlBlock(), TODO_UNSUPPORTED_DESC)));
    }

    private static String convertMUnitExpression(Context ctx, String muleExpr) {
        if (muleExpr == null || muleExpr.isEmpty()) {
            return "()";
        }
        if (muleExpr.startsWith("#[") && muleExpr.endsWith("]")) {
            String inner = muleExpr.substring(2, muleExpr.length() - 1).trim();
            return convertInnerExpression(ctx, inner);
        }
        return "\"" + escapeBalString(muleExpr) + "\"";
    }

    private static String convertInnerExpression(Context ctx, String inner) {
        if (inner.equals("payload")) {
            return Constants.PAYLOAD_FIELD_ACCESS;
        }
        if (inner.startsWith("payload.")) {
            return Constants.PAYLOAD_FIELD_ACCESS + inner.substring("payload".length());
        }
        if (inner.startsWith("vars.") || inner.startsWith("vars[")) {
            return Constants.VARS_FIELD_ACCESS + inner.substring("vars".length());
        }
        if (inner.equals(ATTRIBUTES_STATUS_CODE) && ctx.attributesOrigin == Context.AttributesOrigin.HTTP_REQUEST
                && ctx.httpRequestResponseVar.isPresent()) {
            return ctx.httpRequestResponseVar.get() + ".statusCode";
        }
        if (inner.startsWith("attributes.")) {
            return Constants.ATTRIBUTES_FIELD_ACCESS + inner.substring("attributes".length());
        }
        if (isSingleQuotedLiteral(inner)) {
            return "\"" + escapeBalString(inner.substring(1, inner.length() - 1)) + "\"";
        }
        String trimmed = inner.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return trimmed;
        }
        if (isLiteralValue(trimmed)) {
            return trimmed;
        }
        try {
            // Unwrapped text is read as a string template, so the expression goes back inside #[...]
            return ConversionUtils.convertMuleExprToBal(ctx, "#[" + inner + "]");
        } catch (ScriptConversionException e) {
            return "/* TODO: convert expression: " + inner + " */ ()";
        }
    }

    private static boolean isSingleQuotedLiteral(String expr) {
        return expr.length() >= 2 && expr.startsWith("'") && expr.indexOf('\'', 1) == expr.length() - 1;
    }

    private static boolean isLiteralValue(String expr) {
        if (expr.equals("true") || expr.equals("false") || expr.equals("null")) {
            return true;
        }
        try {
            Double.parseDouble(expr);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String extractMatcherArgument(String matcherExpr, String matcherName) {
        int start = matcherExpr.indexOf(matcherName + "(");
        if (start < 0) {
            return matcherExpr;
        }
        int argStart = start + matcherName.length() + 1;
        int depth = 1;
        int i = argStart;
        while (i < matcherExpr.length() && depth > 0) {
            char c = matcherExpr.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
            i++;
        }
        return matcherExpr.substring(argStart, i - 1).trim();
    }
}
