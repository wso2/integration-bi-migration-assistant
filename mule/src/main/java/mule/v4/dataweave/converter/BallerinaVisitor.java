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
package mule.v4.dataweave.converter;

import common.BallerinaModel.Statement.BallerinaStatement;
import io.ballerina.compiler.internal.parser.LexerTerminals;
import mule.common.DWConversionStats;
import mule.v4.Constants;
import mule.v4.Context;
import mule.v4.ConversionUtils;
import mule.v4.dataweave.converter.builder.IfStatementBuilder;
import mule.v4.dataweave.parser.DataWeaveBaseVisitor;
import mule.v4.dataweave.parser.DataWeaveParser;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ErrorNode;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static common.BallerinaModel.BlockFunctionBody;
import static common.BallerinaModel.Expression;
import static common.BallerinaModel.ExpressionFunctionBody;
import static common.BallerinaModel.ExternFunctionBody;
import static common.BallerinaModel.Function;
import static common.BallerinaModel.FunctionBody;
import static common.BallerinaModel.Import;
import static common.BallerinaModel.Parameter;
import static common.BallerinaModel.Statement;
import static common.ConversionUtils.typeFrom;
import static mule.v4.Constants.ATTRIBUTES_FIELD_ACCESS;
import static mule.v4.Constants.BAL_HANDLE_TYPE;
import static mule.v4.Constants.BAL_INT_TYPE;
import static mule.v4.Constants.BAL_STRING_TYPE;
import static mule.v4.Constants.HTTP_REQUEST_REF;
import static mule.v4.Constants.HTTP_REQUEST_TYPE;
import static mule.v4.Constants.URI_PARAMS_REF;

public class BallerinaVisitor extends DataWeaveBaseVisitor<Void> {

    private final DWContext dwContext;
    private final Context ctx;
    private int varCount = 0;
    private final String namePrefix;
    private final Map<String, Integer> prefixCounters;

    private final DWConversionStats stats;

    public BallerinaVisitor(DWContext context, Context ctx, DWConversionStats dwConversionStats, String namePrefix,
                            Map<String, Integer> prefixCounters) {
        Objects.requireNonNull(namePrefix);
        assert !namePrefix.isEmpty();
        this.dwContext = context;
        this.ctx = ctx;
        this.stats = dwConversionStats;
        this.namePrefix = namePrefix;
        this.prefixCounters = prefixCounters;
    }

    @Override
    public Void visitScript(DataWeaveParser.ScriptContext ctx) {
        if (ctx.header() != null) {
            visit(ctx.header());
        }
        if (ctx.body() != null) {
            visit(ctx.body());
        }
        return null;
    }

    @Override
    public Void visitDwVersion(DataWeaveParser.DwVersionContext ctx) {
        this.dwContext.currentScriptContext.dwVersion = ctx.NUMBER().getText();
        return null;
    }

    @Override
    public Void visitOutputDirective(DataWeaveParser.OutputDirectiveContext ctx) {
        TerminalNode mediaType = ctx.MEDIA_TYPE();
        this.dwContext.currentScriptContext.outputType = DWUtils.findBallerinaType(mediaType.getText());
        stats.record(DWConstruct.OUTPUT_DIRECTIVE, true);
        return null;
    }

    @Override
    public Void visitImportDirective(DataWeaveParser.ImportDirectiveContext ctx) {
        stats.record(DWConstruct.NAMESPACE_DIRECTIVE, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitNamespaceDirective(DataWeaveParser.NamespaceDirectiveContext ctx) {
        stats.record(DWConstruct.NAMESPACE_DIRECTIVE, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitVariableDeclaration(DataWeaveParser.VariableDeclarationContext ctx) {
        String expression = ctx.expression().getText();
        String dwType = DWUtils.getVarTypeFromExpression(expression);
        String ballerinaType = dwType.equals(DWUtils.UNKNOWN) ? "var" : DWUtils.getBallerinaType(dwType, this.ctx);
        visit(ctx.expression());
        String valueExpr = this.dwContext.getExpression();
        ballerinaType = dwType.equals(DWUtils.NUMBER) ? refineNumberType(valueExpr, ballerinaType) : ballerinaType;
        String statement = ballerinaType + " " + ctx.IDENTIFIER().getText() + " " + ctx.ASSIGN().getText() + " "
                + valueExpr + ";";
        this.dwContext.currentScriptContext.addStatement(new BallerinaStatement(statement));
        // The variable hides a built-in of the same name, such as correlationId
        this.dwContext.currentScriptContext.varNames.put(ctx.IDENTIFIER().getText(), ctx.IDENTIFIER().getText());
        stats.record(DWConstruct.VARIABLE_DECLARATION, true);
        return null;
    }

    @Override
    public Void visitFunctionDeclaration(DataWeaveParser.FunctionDeclarationContext ctx) {
        stats.record(DWConstruct.FUNCTION_DECLARATION, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitTypeDeclaration(DataWeaveParser.TypeDeclarationContext ctx) {
        stats.record(DWConstruct.FUNCTION_DECLARATION, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    private String refineNumberType(String valueExpr, String ballerinaType) {
        if (valueExpr.contains(".")) {
            return "float";
        }
        return ballerinaType;
    }

    @Override
    public Void visitBody(DataWeaveParser.BodyContext ctx) {
        int count = prefixCounters.getOrDefault(namePrefix, 0);
        String methodName = count == 0 ? namePrefix : namePrefix + count;
        prefixCounters.put(namePrefix, count + 1);
        visitChildren(ctx);
        Expression.BallerinaExpression expr = dwContext.finalizeFunction();
        String outputType = dwContext.currentScriptContext.outputType;
        if (dwContext.currentScriptContext.containsCheck) {
            outputType = dwContext.currentScriptContext.outputType + "|error";
        }
        this.dwContext.functionNames.add(methodName);
        FunctionBody functionBody;
        if (dwContext.isSingleExpression) {
            functionBody = new ExpressionFunctionBody(expr);
        } else {
            functionBody = new BlockFunctionBody(dwContext.currentScriptContext.getStatements());
        }
        this.ctx.currentFileCtx.balConstructs.functions.add(Function.publicFunction(methodName,
                Constants.FUNC_PARAMS_WITH_CONTEXT, typeFrom(outputType), functionBody));
        return null;
    }

    @Override
    public Void visitMultiFieldObject(DataWeaveParser.MultiFieldObjectContext ctx) {
        String mainExpr = dwContext.getExpression();
        List<String> keyValuePairs = new ArrayList<>();
        int checkCount = 0;
        for (var field : ctx.objectField()) {
            visit(field);
            String expr = dwContext.getExpression();
            if (expr.contains("check")) {
                checkCount++;
            }
            keyValuePairs.add(expr);
        }
        String delimiter = ",";
        if (checkCount > 1) {
            delimiter = delimiter + System.lineSeparator();
        }

        dwContext.append(mainExpr).append("{").append(keyValuePairs.size() >= 2 ? System.lineSeparator() : " ")
                .append(String.join(delimiter, keyValuePairs)).append(" }");
        dwContext.currentScriptContext.currentType = DWUtils.OBJECT;
        stats.record(DWConstruct.OBJECT, true);
        return null;
    }

    @Override
    public Void visitSingleFieldObject(DataWeaveParser.SingleFieldObjectContext ctx) {
        visit(ctx.objectField());
        String keyValue = dwContext.getExpression();
        dwContext.append("{ ").append(keyValue).append(" }");
        dwContext.currentScriptContext.currentType = DWUtils.OBJECT;
        stats.record(DWConstruct.OBJECT, true);
        return null;
    }

    @Override
    public Void visitEmptyObject(DataWeaveParser.EmptyObjectContext ctx) {
        dwContext.append(DWUtils.CURLY_START_BRACKET).append(DWUtils.CURLY_END_BRACKET);
        dwContext.currentScriptContext.currentType = DWUtils.OBJECT;
        stats.record(DWConstruct.OBJECT, true);
        return null;
    }

    @Override
    public Void visitUnquotedKeyField(DataWeaveParser.UnquotedKeyFieldContext ctx) {
        String key = "\"" + ctx.IDENTIFIER().getText() + "\"";
        visit(ctx.expression());
        String value = dwContext.getExpression();
        dwContext.append(key + ": " + value);
        return null;
    }

    @Override
    public Void visitQuotedKeyField(DataWeaveParser.QuotedKeyFieldContext ctx) {
        String key = ctx.STRING().getText();
        visit(ctx.expression());
        String value = dwContext.getExpression();
        if (!isBasicType(dwContext.currentScriptContext.currentType)) {
            value += ".ensureType(" + dwContext.currentScriptContext.outputType + ")";
            if (!value.startsWith("check")) {
                value = "check " + value;
                this.dwContext.currentScriptContext.containsCheck = true;
            }
        }
        dwContext.append(key + ": " + value);
        return null;
    }

    @Override
    public Void visitDynamicKeyField(DataWeaveParser.DynamicKeyFieldContext ctx) {
        List<DataWeaveParser.ExpressionContext> expressions = ctx.expression();
        visit(expressions.get(0));
        String key = dwContext.getExpression();
        if (!key.startsWith("\"") && !key.contains(".toString()")) {
            key = key + ".toString()";
        }
        visit(expressions.get(1));
        String value = dwContext.getExpression();
        if (!isBasicType(dwContext.currentScriptContext.currentType)) {
            value += ".ensureType(" + dwContext.currentScriptContext.outputType + ")";
            if (!value.startsWith("check")) {
                value = "check " + value;
                this.dwContext.currentScriptContext.containsCheck = true;
            }
        }
        dwContext.append("[" + key + "]: " + value);
        return null;
    }

    @Override
    public Void visitConditionalField(DataWeaveParser.ConditionalFieldContext ctx) {
        visit(ctx.objectField());
        String field = dwContext.getExpression();
        visit(ctx.expression());
        String condition = dwContext.getExpression();
        dwContext.append("...(" + condition + " ? { " + field + " } : {})");
        stats.record(DWConstruct.CONDITIONAL_FIELD, false);
        return null;
    }

    private boolean isBasicType(String currentType) {
        return currentType.equals(DWUtils.UNKNOWN) || currentType.equals(DWUtils.STRING) ||
                currentType.equals(DWUtils.NUMBER) || currentType.equals(DWUtils.BOOLEAN) ||
                currentType.equals(DWUtils.PAYLOAD);
    }

    @Override
    public Void visitArrayExpression(DataWeaveParser.ArrayExpressionContext ctx) {
        return visit(ctx.array());
    }

    @Override
    public Void visitSelectorExpressionWrapperWithDefault(
            DataWeaveParser.SelectorExpressionWrapperWithDefaultContext ctx) {
        dwContext.inDefaultAccess = true;
        boolean headerAttributeAccess = isHeaderAttributeAccess(ctx.primaryExpression());
        boolean uriParamAttributeAccess = isUriParamAttributeAccess(ctx.primaryExpression());
        boolean queryParamAttributeAccess = isQueryParamAttributeAccess(ctx.primaryExpression());
        StringBuilder exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
        if (headerAttributeAccess) {
            handleAttributeHeaderAccess(ctx.primaryExpression(), ctx.selectorExpression());
        } else if (uriParamAttributeAccess) {
            handleAttributeUriParamAccess(ctx.primaryExpression(), ctx.selectorExpression());
        } else if (queryParamAttributeAccess) {
            handleAttributeQueryParamAccess(ctx.primaryExpression(), ctx.selectorExpression());
        } else {
            visitSelection(ctx.primaryExpression(), ctx.selectorExpression());
        }
        if (headerAttributeAccess | uriParamAttributeAccess) {
            dwContext.append(" : ");
        } else {
            dwContext.append(" ?: ");
        }
        visit(ctx.expression());
        if (headerAttributeAccess | uriParamAttributeAccess) {
            exprBuilder.append(")");
        }
        dwContext.inDefaultAccess = false;
        return null;
    }

    private static boolean isHeaderAttributeAccess(DataWeaveParser.PrimaryExpressionContext primaryExpression) {
        return primaryExpression.getText().equals("attributes.headers");
    }

    private static boolean isUriParamAttributeAccess(DataWeaveParser.PrimaryExpressionContext primaryExpression) {
        return primaryExpression.getText().equals("attributes.uriParams");
    }

    private static boolean isQueryParamAttributeAccess(DataWeaveParser.PrimaryExpressionContext primaryExpression) {
        return primaryExpression.getText().equals("attributes.queryParams");
    }

    private void handleAttributeHeaderAccess(DataWeaveParser.PrimaryExpressionContext primaryExpression,
                                             DataWeaveParser.SelectorExpressionContext selectorExpression) {
        var exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
        exprBuilder.append("(");
        contextRequestMethodCall(selectorExpression, "hasHeader");
        exprBuilder.append(" ? ");
        contextRequestMethodCall(selectorExpression, "getHeader");
        dwContext.addCheckExpr();
    }

    private void contextRequestMethodCall(DataWeaveParser.SelectorExpressionContext selectorExpression,
                                          String methodName) {
        var exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
        exprBuilder.append("(<").append(HTTP_REQUEST_TYPE).append(">").append(ATTRIBUTES_FIELD_ACCESS).append(".")
                .append(HTTP_REQUEST_REF).append(").").append(methodName).append("(\"");
        this.dwContext.inKeyAccess = true;
        visit(selectorExpression);
        this.dwContext.inKeyAccess = false;
        exprBuilder.append("\")");
    }

    private void handleAttributeQueryParamAccess(DataWeaveParser.PrimaryExpressionContext primaryExpression,
                                                 DataWeaveParser.SelectorExpressionContext selectorExpression) {
        var exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
        contextRequestMethodCall(selectorExpression, "getQueryParamValue");
    }

    private void handleAttributeUriParamAccess(DataWeaveParser.PrimaryExpressionContext primaryExpression,
                                               DataWeaveParser.SelectorExpressionContext selectorExpression) {
        var exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
        exprBuilder.append("(");
        attributeAttributeUriParamAccess(selectorExpression, "hasKey");
        exprBuilder.append(" ? ");
        attributeAttributeUriParamAccess(selectorExpression, "get");
        dwContext.addCheckExpr();
    }

    private void attributeAttributeUriParamAccess(DataWeaveParser.SelectorExpressionContext selectorExpression,
                                                  String methodName) {
        var exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
        exprBuilder.append(ATTRIBUTES_FIELD_ACCESS).append(".").append(URI_PARAMS_REF).append(".").append(methodName)
                .append("(\"");
        this.dwContext.inKeyAccess = true;
        visit(selectorExpression);
        this.dwContext.inKeyAccess = false;
        exprBuilder.append("\")");
    }


    @Override
    public Void visitArray(DataWeaveParser.ArrayContext ctx) {
        List<String> elements = new ArrayList<>();
        for (var expr : ctx.expression()) {
            visit(expr);
            elements.add(dwContext.getExpression());
        }
        dwContext.append("[").append(String.join(", ", elements)).append("]");
        dwContext.currentScriptContext.currentType = DWUtils.ARRAY;
        stats.record(DWConstruct.ARRAY, true);
        return null;
    }

    @Override
    public Void visitLiteralExpression(DataWeaveParser.LiteralExpressionContext ctx) {
        return visit(ctx.literal());
    }

    @Override
    public Void visitLiteral(DataWeaveParser.LiteralContext ctx) {
        if (ctx.STRING() != null) {
            this.dwContext.currentScriptContext.currentType = DWUtils.STRING;
            String text = ctx.STRING().getText();
            if (text.startsWith("'")) {
                text = "\"" + text.substring(1, text.length() - 1) + "\"";
            }
            this.dwContext.append(text);
        } else if (ctx.NUMBER() != null) {
            this.dwContext.currentScriptContext.currentType = DWUtils.NUMBER;
            this.dwContext.append(ctx.NUMBER().getText());
        } else if (ctx.BOOLEAN() != null) {
            this.dwContext.currentScriptContext.currentType = DWUtils.BOOLEAN;
            this.dwContext.append(ctx.BOOLEAN().getText());
        } else if (ctx.DATE() != null) {
            this.dwContext.currentScriptContext.currentType = DWUtils.DATE;
            this.ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_TIME));
            this.dwContext.currentScriptContext.containsCheck = true;
            this.dwContext.append("check time:civilFromString(");
            String dateString = ctx.DATE().getText();
            this.dwContext.append("\"" + dateString.substring(1, dateString.length() - 1) + "\"");
            this.dwContext.append(")");
        } else if (ctx.REGEX() != null) {
            this.dwContext.currentScriptContext.currentType = DWUtils.STRING;
            stats.record(DWConstruct.LITERAL, false);
            dwContext.addUnsupportedComment(ctx.getText());
            return null;
        } else {
            this.dwContext.currentScriptContext.currentType = DWUtils.NULL;
            this.dwContext.append("()");
        }
        stats.record(DWConstruct.LITERAL, true);
        return null;
    }

    @Override
    public Void visitFunctionCall(DataWeaveParser.FunctionCallContext ctx) {
        if (ctx.qualifiedIdentifier().IDENTIFIER().size() == 2 &&
                ctx.qualifiedIdentifier().IDENTIFIER(0).getText().equals("Mule") &&
                ctx.qualifiedIdentifier().IDENTIFIER(1).getText().equals("p")) {
            // Handle Mule::p function calls as environment variable accesses
            assert ctx.expression().size() == 1;
            String configurableVarName = ConversionUtils.processPropertyName(this.ctx, ctx.expression(0).getText());
            dwContext.append(configurableVarName);
            stats.record(DWConstruct.FUNCTION_CALL, true);
            return null;
        }

        String functionName = ctx.qualifiedIdentifier().getText();
        List<String> arguments = new ArrayList<>();
        for (var expr : ctx.expression()) {
            visit(expr);
            arguments.add(dwContext.getExpression());
        }
        dwContext.append(functionName).append("(").append(String.join(", ", arguments)).append(")");
        stats.record(DWConstruct.FUNCTION_CALL, true);
        return null;
    }

    @Override
    public Void visitNamedType(DataWeaveParser.NamedTypeContext ctx) {
        this.dwContext.append(ctx.IDENTIFIER().getText());
        return null;
    }

    @Override
    public Void visitStringType(DataWeaveParser.StringTypeContext ctx) {
        this.dwContext.append("String");
        return null;
    }

    @Override
    public Void visitNumberType(DataWeaveParser.NumberTypeContext ctx) {
        this.dwContext.append("Number");
        return null;
    }

    @Override
    public Void visitBooleanType(DataWeaveParser.BooleanTypeContext ctx) {
        this.dwContext.append("Boolean");
        return null;
    }

    @Override
    public Void visitDateTimeType(DataWeaveParser.DateTimeTypeContext ctx) {
        this.dwContext.append("DateTime");
        return null;
    }

    @Override
    public Void visitLocalDateTimeType(DataWeaveParser.LocalDateTimeTypeContext ctx) {
        this.dwContext.append("LocalDateTime");
        return null;
    }

    @Override
    public Void visitDateType(DataWeaveParser.DateTypeContext ctx) {
        this.dwContext.append("Date");
        return null;
    }

    @Override
    public Void visitTimeType(DataWeaveParser.TimeTypeContext ctx) {
        this.dwContext.append("Time");
        return null;
    }

    @Override
    public Void visitObjectType(DataWeaveParser.ObjectTypeContext ctx) {
        this.dwContext.append("Object");
        return null;
    }

    @Override
    public Void visitAnyType(DataWeaveParser.AnyTypeContext ctx) {
        this.dwContext.append("Any");
        return null;
    }

    @Override
    public Void visitSizeOfExpression(DataWeaveParser.SizeOfExpressionContext ctx) {
        visit(ctx.expression());
        String expr = dwContext.getExpression();
        dwContext.append(expr).append(".length()");
        dwContext.currentScriptContext.currentType = DWUtils.NUMBER;
        stats.record(DWConstruct.SIZE_OF, true);
        return null;
    }

    @Override
    public Void visitSizeOfExpressionWithParentheses(DataWeaveParser.SizeOfExpressionWithParenthesesContext ctx) {
        visit(ctx.expression());
        String expr = dwContext.getExpression();
        if (DWUtils.parenthesisNeeded(expr)) {
            expr = "(" + expr + ")";
        }
        dwContext.append(expr).append(".length()");
        dwContext.currentScriptContext.currentType = DWUtils.NUMBER;
        stats.record(DWConstruct.SIZE_OF, true);
        return null;
    }

    @Override
    public Void visitMapExpression(DataWeaveParser.MapExpressionContext ctx) {
        visit(ctx.operationExpression());
        String sourceExpr = dwContext.getExpression();
        DataWeaveParser.InlineLambdaContext inlineLambda = getInlineLambda(ctx.implicitLambdaExpression());
        boolean hasTwoParams = inlineLambda != null && parameterNames(inlineLambda.functionParameters()).size() == 2;

        String varName = sourceExpr;
        if (hasTwoParams) {
            // when source is an array literal, we can directly use it without a let
            if (!DWUtils.isArrayLiteral(sourceExpr)) {
                varName = "list";
                if (DWUtils.parenthesisNeeded(sourceExpr)) {
                    sourceExpr = "(" + sourceExpr + ")";
                }
                dwContext.currentScriptContext.letVariables.add(new DWContext.LetVariableDeclaration(
                        varName, "check %s.cloneWithType()".formatted(sourceExpr), "json[]"));
            }

            String enumeratedVar = "indexMemberPairs";
            dwContext.currentScriptContext.letVariables.add(
                    new DWContext.LetVariableDeclaration(enumeratedVar, varName + ".enumerate()")
            );
            dwContext.append(enumeratedVar).append(".map(").append(System.lineSeparator()).append(" ")
                    .append("indexMemberPair => let ");

            List<String> identifiers = parameterNames(inlineLambda.functionParameters());
            String indexParam = identifiers.get(1);
            String itemParam = identifiers.getFirst();
            dwContext.currentScriptContext.varNames.put(indexParam, indexParam);
            dwContext.currentScriptContext.varNames.put(itemParam, itemParam);

            dwContext.append("int ").append(indexParam).append(" = indexMemberPair[0], ");
            dwContext.append("var ").append(itemParam).append(" = indexMemberPair[1] in ");

            visit(inlineLambda.expression());
            dwContext.append(System.lineSeparator()).append(")");
        } else {
            dwContext.currentScriptContext.varTypes.put(varName, "var");
            dwContext.currentScriptContext.varTypes.put(DWUtils.ELEMENT_ARG, "var");
            dwContext.currentScriptContext.varNames.put(DWUtils.DW_INDEX_IDENTIFIER, varName);
            if (sourceExpr.equals(DWUtils.DW_PAYLOAD_IDENTIFIER)) {
                dwContext.append(sourceExpr);
            } else {
                if (DWUtils.isArrayLiteral(sourceExpr)) {
                    // If the source is an array literal, we can directly use it without a let
                    dwContext.append(sourceExpr);
                } else {
                    if (DWUtils.parenthesisNeeded(sourceExpr)) {
                        sourceExpr = "(" + sourceExpr + ")";
                    }
                    String letExpr = "check " + sourceExpr + ".cloneWithType()";
                    String letVarName = "array";
                    dwContext.currentScriptContext.letVariables.add(
                            new DWContext.LetVariableDeclaration(letVarName, letExpr, "json[]")
                    );
                    dwContext.append(letVarName);
                }
            }
            dwContext.append(".map(");
            visit(ctx.implicitLambdaExpression());
            dwContext.append(")");
        }
        stats.record(DWConstruct.MAP, true);
        return null;
    }

    private DataWeaveParser.InlineLambdaContext getInlineLambda(DataWeaveParser.ImplicitLambdaExpressionContext ctx) {
        if (ctx.inlineLambda() != null) {
            return ctx.inlineLambda();
        }
        if (ctx.implicitLambdaExpression() != null) {
            return getInlineLambda(ctx.implicitLambdaExpression());
        }
        if (ctx.expression() != null) {
            return findInlineLambdaInExpression(ctx.expression());
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInExpression(
            DataWeaveParser.ExpressionContext expr) {
        assert expr != null;
        if (expr.operationExpression() != null) {
            return findInlineLambdaInOperationExpression(expr.operationExpression());
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInOperationExpression(
            DataWeaveParser.OperationExpressionContext opExpr) {
        assert opExpr != null;
        if (opExpr instanceof DataWeaveParser.OperationExpressionWrapperContext wrapper) {
            return findInlineLambdaInDefaultExpression(wrapper.defaultExpression());
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInDefaultExpression(
            DataWeaveParser.DefaultExpressionContext defExpr) {
        assert defExpr != null;
        if (!defExpr.logicalOrExpression().isEmpty()) {
            return findInlineLambdaInLogicalOrExpression(defExpr.logicalOrExpression(0));
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInLogicalOrExpression(
            DataWeaveParser.LogicalOrExpressionContext logOrExpr) {
        assert logOrExpr != null;
        if (!logOrExpr.logicalAndExpression().isEmpty()) {
            return findInlineLambdaInLogicalAndExpression(logOrExpr.logicalAndExpression(0));
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInLogicalAndExpression(
            DataWeaveParser.LogicalAndExpressionContext logAndExpr) {
        assert logAndExpr != null;
        if (!logAndExpr.equalityExpression().isEmpty()) {
            return findInlineLambdaInEqualityExpression(logAndExpr.equalityExpression(0));
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInEqualityExpression(
            DataWeaveParser.EqualityExpressionContext eqExpr) {
        assert eqExpr != null;
        if (!eqExpr.relationalExpression().isEmpty()) {
            return findInlineLambdaInRelationalExpression(eqExpr.relationalExpression(0));
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInRelationalExpression(
            DataWeaveParser.RelationalExpressionContext relExpr) {
        assert relExpr != null;
        if (relExpr instanceof DataWeaveParser.RelationalComparisonContext cmp) {
            if (!cmp.additiveExpression().isEmpty()) {
                return findInlineLambdaInAdditiveExpression(cmp.additiveExpression(0));
            }
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInAdditiveExpression(
            DataWeaveParser.AdditiveExpressionContext addExpr) {
        assert addExpr != null;
        if (!addExpr.multiplicativeExpression().isEmpty()) {
            return findInlineLambdaInMultiplicativeExpression(addExpr.multiplicativeExpression(0));
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInMultiplicativeExpression(
            DataWeaveParser.MultiplicativeExpressionContext mulExpr) {
        assert mulExpr != null;
        if (!mulExpr.typeCoercionExpression().isEmpty()) {
            return findInlineLambdaInTypeCoercionExpression(mulExpr.typeCoercionExpression(0));
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInTypeCoercionExpression(
            DataWeaveParser.TypeCoercionExpressionContext typeExpr) {
        assert typeExpr != null;
        if (typeExpr.unaryExpression() != null) {
            return findInlineLambdaInUnaryExpression(typeExpr.unaryExpression());
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInUnaryExpression(
            DataWeaveParser.UnaryExpressionContext unaryExpr) {
        assert unaryExpr != null;
        if (unaryExpr instanceof DataWeaveParser.PrimaryExpressionWrapperContext wrapper) {
            return findInlineLambdaInPrimaryExpression(wrapper.primaryExpression());
        }
        return null;
    }

    private DataWeaveParser.InlineLambdaContext findInlineLambdaInPrimaryExpression(
            DataWeaveParser.PrimaryExpressionContext primExpr) {
        assert primExpr != null;
        if (primExpr instanceof DataWeaveParser.LambdaExpressionContext lambdaCtx) {
            return lambdaCtx.inlineLambda();
        }
        if (primExpr instanceof DataWeaveParser.GroupedExpressionContext groupedCtx) {
            return findInlineLambdaInExpression(groupedCtx.grouped().expression());
        }
        return null;
    }

    @Override
    public Void visitOperationExpressionWrapper(DataWeaveParser.OperationExpressionWrapperContext ctx) {
        return visit(ctx.defaultExpression());
    }

    @Override
    public Void visitDefaultExpression(DataWeaveParser.DefaultExpressionContext ctx) {
        if (ctx.DEFAULT() != null &&
                unwrapSingleChildren(ctx.logicalOrExpression(0)) instanceof
                        DataWeaveParser.TypeCoercionExpressionContext coercion) {
            dwContext.defaultGuardedCoercions.add(coercion);
        }
        visit(ctx.logicalOrExpression(0));
        if (ctx.DEFAULT() != null) {
            String leftExpr = dwContext.getExpression();
            if (leftExpr.equals(Constants.CORRELATION_ID_FIELD_ACCESS)) {
                leftExpr = Constants.NILABLE_CORRELATION_ID;
            } else if (DWUtils.parenthesisNeeded(leftExpr)) {
                leftExpr = "(" + leftExpr + ")";
            }
            visit(ctx.logicalOrExpression(1));
            String rightExpr = dwContext.getExpression();
            if (DWUtils.parenthesisNeeded(rightExpr)) {
                rightExpr = "(" + rightExpr + ")";
            }
            dwContext.append(leftExpr + " ?: " + rightExpr);
        }
        return null;
    }

    @Override
    public Void visitFilterExpression(DataWeaveParser.FilterExpressionContext ctx) {
        visit(ctx.operationExpression());
        String varName = DWUtils.VAR_PREFIX + varCount++;
        String expression = dwContext.getExpression();
        String castStatement;
        if (!this.dwContext.currentScriptContext.currentType.equals(DWUtils.ARRAY)) {
            castStatement = "json[] " + varName + " = check (" + expression + ").ensureType();";
            dwContext.currentScriptContext.containsCheck = true;
            dwContext.currentScriptContext.varTypes.put(varName, "json[]");
            dwContext.currentScriptContext.varTypes.put(DWUtils.ELEMENT_ARG, "json");
        } else {
            castStatement = "var " + varName + " = " + expression + ";";
            dwContext.currentScriptContext.varTypes.put(varName, "var");
            dwContext.currentScriptContext.varTypes.put(DWUtils.ELEMENT_ARG, "var");
        }
        dwContext.currentScriptContext.varNames.put(DWUtils.DW_INDEX_IDENTIFIER, varName);
        dwContext.currentScriptContext.addStatement(new BallerinaStatement(castStatement));
        dwContext.append(varName).append(".filter(");
        visit(ctx.implicitLambdaExpression());
        dwContext.append(")");
        stats.record(DWConstruct.FILTER, true);
        return null;
    }

    @Override
    public Void visitReplaceExpression(DataWeaveParser.ReplaceExpressionContext ctx) {
        String regexVar = "pattern";
        String statement = "string:RegExp " + regexVar + " = re `" + ctx.REGEX().getText() + "`;";
        dwContext.currentScriptContext.addStatement(new BallerinaStatement(statement));
        visit(ctx.operationExpression());
        String lhsExpr = dwContext.getExpression();
        dwContext.append(regexVar + ".replace(");
        dwContext.append(lhsExpr);
        dwContext.append(", ");
        visit(ctx.expression());
        dwContext.append(")");
        stats.record(DWConstruct.REPLACE, true);
        return null;
    }

    @Override
    public Void visitLogicalOrExpression(DataWeaveParser.LogicalOrExpressionContext ctx) {
        if (ctx.logicalAndExpression().size() == 1) {
            return visit(ctx.logicalAndExpression(0));
        }
        visit(ctx.logicalAndExpression(0));
        StringBuilder statement = new StringBuilder(dwContext.getExpression());
        for (int i = 1; i < ctx.logicalAndExpression().size(); i++) {
            statement.append(" || ");
            visit(ctx.logicalAndExpression(i));
            statement.append(dwContext.getExpression());
        }
        this.dwContext.append(statement.toString());
        stats.record(DWConstruct.OR_OPERATOR, true);
        return null;
    }

    @Override
    public Void visitLogicalAndExpression(DataWeaveParser.LogicalAndExpressionContext ctx) {
        if (ctx.equalityExpression().size() == 1) {
            return visit(ctx.equalityExpression(0));
        }
        visit(ctx.equalityExpression(0));
        StringBuilder statement = new StringBuilder(dwContext.getExpression());
        for (int i = 1; i < ctx.equalityExpression().size(); i++) {
            statement.append(" && ");
            visit(ctx.equalityExpression(i));
            statement.append(dwContext.getExpression());
        }
        this.dwContext.append(statement.toString());
        stats.record(DWConstruct.AND_OPERATOR, true);
        return null;
    }

    @Override
    public Void visitImplicitLambdaExpression(DataWeaveParser.ImplicitLambdaExpressionContext ctx) {
        String lambdaParam = DWUtils.ELEMENT_ARG;
        if (ctx.inlineLambda() != null) {
            List<String> identifiers = parameterNames(ctx.inlineLambda().functionParameters());
            if (!identifiers.isEmpty()) {
                lambdaParam = identifiers.getFirst();
            }
        }
        dwContext.append(lambdaParam).append("=>");
        String expr;
        if (ctx.inlineLambda() != null) {
            expr = ctx.inlineLambda().getText();
            if (expr.contains(DWUtils.DW_VALUE_IDENTIFIER)) {
                dwContext.commonArgs.put(DWUtils.DW_VALUE_IDENTIFIER, lambdaParam);
            }
            visit(ctx.inlineLambda());
        } else if (ctx.expression() != null) {
            expr = ctx.expression().getText();
            if (expr.contains(DWUtils.DW_VALUE_IDENTIFIER)) {
                dwContext.commonArgs.put(DWUtils.DW_VALUE_IDENTIFIER, lambdaParam);
            }
            visit(ctx.expression());
        }
        stats.record(DWConstruct.LAMBDA_EXPRESSION, true);
        return null;
    }

    @Override
    public Void visitConcatExpression(DataWeaveParser.ConcatExpressionContext ctx) {
        visitRequiringValue(ctx.operationExpression());
        String leftExpr = dwContext.getExpression();
        String leftType = dwContext.currentScriptContext.currentType;
        visitRequiringValue(ctx.defaultExpression());
        String rightExpr = dwContext.getExpression();
        switch (dwContext.currentScriptContext.currentType) {
            case DWUtils.STRING:
                if (!leftType.equals(DWUtils.STRING)) {
                    leftExpr += ".toString()";
                }
                dwContext.append(leftExpr).append(" + ").append(rightExpr);
                break;
            case DWUtils.ARRAY:
                String leftArr = DWUtils.VAR_PREFIX + varCount++;
                String leftArrayStatement = "any[] " + leftArr + " = " + leftExpr + ";";
                dwContext.currentScriptContext.addStatement(new BallerinaStatement(leftArrayStatement));
                String rightArr = DWUtils.VAR_PREFIX + varCount++;
                String rightArrayStatement = "var " + rightArr + " = " + rightExpr + ";";
                dwContext.currentScriptContext.addStatement(new BallerinaStatement(rightArrayStatement));
                dwContext.append(leftArr).append(".push(...").append(rightArr).append(")");
                break;
            case DWUtils.OBJECT:
                dwContext.append("{...").append(leftExpr).append(", ...").append(rightExpr).append("}");
                break;
            default:
                dwContext.append(leftExpr).append(" + ").append(rightExpr);
        }
        stats.record(DWConstruct.CONCAT, true);
        return null;
    }

    // Mule fails at runtime only when the value is actually null, which getHeader matches by failing only when missing
    private void visitRequiringValue(ParserRuleContext operand) {
        headerCaseChain(operand).map(HeaderCaseChain::header).ifPresent(dwContext.valueRequiredSelectors::add);
        visit(operand);
    }

    private record CaseConversion(ParserRuleContext operand, String methodName, DWConstruct construct) {
    }

    private record HeaderCaseChain(DataWeaveParser.SelectorExpressionWrapperContext header,
                                   List<CaseConversion> conversions) {
    }

    private static Optional<HeaderCaseChain> headerCaseChain(ParserRuleContext operand) {
        List<CaseConversion> conversions = new ArrayList<>();
        ParserRuleContext node = operand;
        Optional<CaseConversion> conversion;
        while ((conversion = caseConversion(unwrapSingleChildren(node))).isPresent()) {
            conversions.addFirst(conversion.get());
            node = conversion.get().operand();
        }
        return nilableHeaderSelector(node).map(header -> new HeaderCaseChain(header, conversions));
    }

    private static Optional<CaseConversion> caseConversion(ParseTree node) {
        return switch (node) {
            case DataWeaveParser.UpperExpressionContext upper ->
                    Optional.of(new CaseConversion(upper.expression(), "toUpperAscii", DWConstruct.UPPER));
            case DataWeaveParser.UpperExpressionWithParenthesesContext upper ->
                    Optional.of(new CaseConversion(upper.expression(), "toUpperAscii", DWConstruct.UPPER));
            case DataWeaveParser.LowerExpressionContext lower ->
                    Optional.of(new CaseConversion(lower.expression(), "toLowerAscii", DWConstruct.LOWER));
            case DataWeaveParser.LowerExpressionWithParenthesesContext lower ->
                    Optional.of(new CaseConversion(lower.expression(), "toLowerAscii", DWConstruct.LOWER));
            default -> Optional.empty();
        };
    }

    private static Optional<DataWeaveParser.SelectorExpressionWrapperContext> nilableHeaderSelector(
            ParserRuleContext operand) {
        if (unwrapSingleChildren(operand) instanceof DataWeaveParser.SelectorExpressionWrapperContext selector &&
                isHeaderAttributeAccess(selector.primaryExpression())) {
            return Optional.of(selector);
        }
        return Optional.empty();
    }

    private static ParseTree unwrapSingleChildren(ParseTree node) {
        while (true) {
            if (node instanceof DataWeaveParser.GroupedContext grouped) {
                node = grouped.expression();
            } else if (node.getChildCount() == 1) {
                node = node.getChild(0);
            } else {
                return node;
            }
        }
    }

    @Override
    public Void visitInfixFunctionCall(DataWeaveParser.InfixFunctionCallContext ctx) {
        visit(ctx.operationExpression());
        String leftExpr = dwContext.getExpression();
        visit(ctx.defaultExpression());
        String rightExpr = dwContext.getExpression();
        String functionName = ctx.IDENTIFIER().getText();
        if (DWUtils.DW_JOIN_BY_IDENTIFIER.equals(functionName)) {
            appendJoinByExpression(leftExpr, rightExpr);
        } else {
            dwContext.currentScriptContext.currentType = DWUtils.UNKNOWN;
            dwContext.append(functionName).append("(").append(leftExpr).append(", ").append(rightExpr).append(")");
        }
        stats.record(DWConstruct.INFIX_FUNCTION_CALL, true);
        return null;
    }

    private void appendJoinByExpression(String sourceExpr, String separatorExpr) {
        if (DWUtils.parenthesisNeeded(sourceExpr)) {
            sourceExpr = "(" + sourceExpr + ")";
        }
        String varName = DWUtils.VAR_PREFIX + varCount++;
        dwContext.currentScriptContext.letVariables.add(new DWContext.LetVariableDeclaration(
                varName, "check %s.cloneWithType()".formatted(sourceExpr), "string[]"));
        dwContext.currentScriptContext.containsCheck = true;
        dwContext.currentScriptContext.currentType = DWUtils.STRING;
        dwContext.append("string:'join(").append(separatorExpr).append(", ...").append(varName).append(")");
    }

    @Override
    public Void visitDoBlockExpression(DataWeaveParser.DoBlockExpressionContext ctx) {
        return visit(ctx.doBlock());
    }

    @Override
    public Void visitDoBlock(DataWeaveParser.DoBlockContext ctx) {
        String mainExpr = dwContext.getExpression();
        // The variables of a do block hide a built-in of the same name, such as correlationId, only inside the block
        Map<String, String> outerVarNames = dwContext.currentScriptContext.varNames;
        dwContext.currentScriptContext.varNames = new HashMap<>(outerVarNames);
        List<String> letVariables = new ArrayList<>();
        if (ctx.header() != null) {
            for (DataWeaveParser.DirectiveContext directive : ctx.header().directive()) {
                if (directive.variableDeclaration() == null) {
                    stats.record(DWConstruct.UNSUPPORTED, false);
                    dwContext.addUnsupportedComment(directive.getText());
                    continue;
                }
                letVariables.add(letVariableFrom(directive.variableDeclaration()));
            }
        }
        visit(ctx.expression());
        String resultExpr = dwContext.getExpression();
        dwContext.currentScriptContext.varNames = outerVarNames;
        dwContext.append(mainExpr);
        if (letVariables.isEmpty()) {
            dwContext.append(resultExpr);
        } else {
            dwContext.append("let ").append(String.join(", ", letVariables)).append(" in ").append(resultExpr);
        }
        stats.record(DWConstruct.DO_BLOCK, true);
        return null;
    }

    @NotNull
    private String letVariableFrom(DataWeaveParser.VariableDeclarationContext ctx) {
        String dwType = DWUtils.getVarTypeFromExpression(ctx.expression().getText());
        String ballerinaType = dwType.equals(DWUtils.UNKNOWN) ? "var" : DWUtils.getBallerinaType(dwType, this.ctx);
        visit(ctx.expression());
        String valueExpr = dwContext.getExpression();
        ballerinaType = dwType.equals(DWUtils.NUMBER) ? refineNumberType(valueExpr, ballerinaType) : ballerinaType;
        dwContext.currentScriptContext.varNames.put(ctx.IDENTIFIER().getText(), ctx.IDENTIFIER().getText());
        stats.record(DWConstruct.VARIABLE_DECLARATION, true);
        return ballerinaType + " " + ctx.IDENTIFIER().getText() + " = " + valueExpr;
    }

    @Override
    public Void visitLambdaExpression(DataWeaveParser.LambdaExpressionContext ctx) {
        return visit(ctx.inlineLambda());
    }

    @Override
    public Void visitInlineLambda(DataWeaveParser.InlineLambdaContext ctx) {
        List<String> identifiers = parameterNames(ctx.functionParameters());
        if (identifiers.size() == 1) {
            String paramName = identifiers.getFirst();
            this.dwContext.currentScriptContext.varNames.put(paramName, paramName);
        } else {
            String firstParam = identifiers.getFirst();
            this.dwContext.currentScriptContext.varNames.put(firstParam, firstParam);
            this.dwContext.currentScriptContext.varNames.put(identifiers.get(1),
                    this.dwContext.currentScriptContext.varNames.get(DWUtils.DW_INDEX_IDENTIFIER) + ".indexOf(" +
                            firstParam + ")");
        }
        return visit(ctx.expression());
    }

    @NotNull
    private static List<String> parameterNames(DataWeaveParser.FunctionParametersContext ctx) {
        return ctx.functionParameter().stream().map(param -> param.IDENTIFIER().getText()).toList();
    }

    @Override
    public Void visitEqualityExpression(DataWeaveParser.EqualityExpressionContext ctx) {
        if (ctx.relationalExpression().size() == 1) {
            return visit(ctx.relationalExpression(0));
        }
        visit(ctx.relationalExpression(0));
        StringBuilder statement = new StringBuilder(dwContext.getExpression());
        for (int i = 1; i < ctx.relationalExpression().size(); i++) {
            statement.append(" ").append(ctx.OPERATOR_EQUALITY(i - 1).getText()).append(" ");
            visit(ctx.relationalExpression(i));
            statement.append(dwContext.getExpression());
        }
        this.dwContext.append(statement.toString());
        stats.record(DWConstruct.EQUALITY_OPERATOR, true);
        return null;
    }

    @Override
    public Void visitRelationalComparison(DataWeaveParser.RelationalComparisonContext ctx) {
        if (ctx.additiveExpression().size() == 1) {
            return visit(ctx.additiveExpression(0));
        }
        visit(ctx.additiveExpression(0));
        StringBuilder statement = new StringBuilder(dwContext.getExpression());
        for (int i = 1; i < ctx.additiveExpression().size(); i++) {
            statement.append(" ").append(ctx.OPERATOR_RELATIONAL(i - 1).getText()).append(" ");
            visit(ctx.additiveExpression(i));
            statement.append(dwContext.getExpression());
        }
        this.dwContext.append(statement.toString());
        stats.record(DWConstruct.RELATIONAL_OPERATOR, true);
        return null;
    }

    @Override
    public Void visitIsExpression(DataWeaveParser.IsExpressionContext ctx) {
        visit(ctx.additiveExpression());
        String expression = dwContext.getExpression();
        visit(ctx.typeExpression());
        String typeExpression = dwContext.getExpression();
        dwContext.append(expression).append(" is ").append(typeExpression);
        stats.record(DWConstruct.TYPE_EXPRESSION, false);
        return null;
    }

    @Override
    public Void visitAdditiveExpression(DataWeaveParser.AdditiveExpressionContext ctx) {
        if (ctx.multiplicativeExpression().size() == 1) {
            return visit(ctx.multiplicativeExpression(0));
        }
        visit(ctx.multiplicativeExpression(0));
        StringBuilder expression = new StringBuilder(dwContext.getExpression());
        for (int i = 1; i < ctx.multiplicativeExpression().size(); i++) {
            String operator = ctx.additiveOperator(i - 1).getText();
            visit(ctx.multiplicativeExpression(i));
            String rightExpression = dwContext.getExpression();
            expression.append(" ").append(operator).append(" ").append(rightExpression);
        }
        dwContext.append(expression.toString());
        stats.record(DWConstruct.ADDITIVE_OPERATOR, true);
        return null;
    }

    @Override
    public Void visitMultiplicativeExpression(DataWeaveParser.MultiplicativeExpressionContext ctx) {
        if (ctx.typeCoercionExpression().size() == 1) {
            return visit(ctx.typeCoercionExpression(0));
        }
        visit(ctx.typeCoercionExpression(0));
        StringBuilder expression = new StringBuilder(dwContext.getExpression());
        for (int i = 1; i < ctx.typeCoercionExpression().size(); i++) {
            String operator = ctx.OPERATOR_MULTIPLICATIVE(i - 1).getText();
            visit(ctx.typeCoercionExpression(i));
            String rightExpression = dwContext.getExpression();
            expression.append(" ").append(operator).append(" ").append(rightExpression);
        }
        dwContext.append(expression.toString());
        stats.record(DWConstruct.MULTIPLICATIVE_OPERATOR, true);
        return null;
    }

    @Override
    public Void visitTypeCoercionExpression(DataWeaveParser.TypeCoercionExpressionContext ctx) {
        if (ctx.typeExpression() == null) {
            return visit(ctx.unaryExpression());
        }
        // DataWeave's default catches the error of coercing null, so a missing header falls back to the default
        if (dwContext.defaultGuardedCoercions.contains(ctx) &&
                nilableHeaderSelector(ctx.typeCoercionExpression()).isPresent()) {
            visit(ctx.typeCoercionExpression());
            String headerExpr = dwContext.getExpression();
            String varName = DWUtils.VAR_PREFIX + varCount++;
            appendCoercion(ctx, varName);
            dwContext.append("let string? %1$s = %2$s in %1$s is () ? () : %3$s"
                    .formatted(varName, headerExpr, dwContext.getExpression()));
            return null;
        }
        visitRequiringValue(ctx.typeCoercionExpression());
        appendCoercion(ctx, dwContext.getExpression());
        return null;
    }

    private void appendCoercion(DataWeaveParser.TypeCoercionExpressionContext ctx, String expression) {
        String type = ctx.typeExpression().getText();
        String balType = DWUtils.getBallerinaType(type, this.ctx);
        boolean supported = balType.equals("map<anydata>") || type.equals("any");
        stats.record(DWConstruct.TYPE_COERCION, supported);
        switch (balType) {
            case "string":
                if (this.dwContext.currentScriptContext.currentType.equals(DWUtils.NUMBER)) {
                    if (ctx.formatOption() != null) {
                        if (!this.ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.INT_TO_STRING)) {
                            this.ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_JAVA));
                            this.ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.INT_TO_STRING);
                            this.ctx.currentFileCtx.balConstructs.functions.add(getIntToStringFunction());
                        }
                        this.dwContext.currentScriptContext.exprBuilder.append(DWUtils.INT_TO_STRING)
                                .append("(").append(expression).append(", ")
                                .append(ctx.formatOption().STRING().getText()).append(")");
                    } else {
                        this.dwContext.append(methodReceiver(expression)).append(".toString()");
                    }
                } else if (this.dwContext.currentScriptContext.currentType.equals(DWUtils.IDENTIFIER)) {
                    if (ctx.formatOption() != null) {
                        if (expression.startsWith(DWUtils.GET_CURRENT_TIME_STRING)) {
                            if (!this.ctx.currentFileCtx.balConstructs.utilFunctions
                                    .contains(DWUtils.FORMAT_DATE_TIME_STRING)) {
                                this.ctx.currentFileCtx.balConstructs.functions
                                        .add(generateFormatDateTimeToStringFunctions());
                            }
                            this.dwContext.append(DWUtils.GET_FORMATTED_STRING_FROM_DATE).append("(")
                                    .append(expression).append(", ").append(ctx.formatOption().STRING().getText())
                                    .append(")");
                            return;
                        }
                        this.dwContext.currentScriptContext.exprBuilder.append("string:join(").append(expression)
                                .append(", ").append(ctx.formatOption().STRING().getText()).append(")");
                    } else {
                        this.dwContext.append(methodReceiver(expression)).append(".toString()");
                    }
                } else {
                    this.dwContext.append(methodReceiver(expression)).append(".toString()");
                }
                break;
            case "int":
                if (this.dwContext.currentScriptContext.currentType.equals(DWUtils.STRING)) {
                    this.dwContext.currentScriptContext.exprBuilder.append("check int:fromString(")
                            .append(expression).append(")");
                    this.dwContext.currentScriptContext.containsCheck = true;
                } else if (this.dwContext.currentScriptContext.currentType.equals(DWUtils.DATE)) {
                    DataWeaveParser.FormatOptionContext formatOption = ctx.formatOption();
                    if (formatOption != null && formatOption.STRING().getText().equals(DWUtils.MILLISECONDS)) {
                        String utcStmt = "time:Utc " + DWUtils.UTC_VAR + " = check time:utcFromCivil(" +
                                expression + ");";
                        this.dwContext.currentScriptContext.containsCheck = true;
                        this.dwContext.currentScriptContext.addStatement(new BallerinaStatement(utcStmt));
                        this.dwContext.append("(" + DWUtils.UTC_VAR + "[0] * 1000 + <int>(" + DWUtils.UTC_VAR +
                                "[1] * 1000))");
                    } else {
                        this.dwContext.append("(check time:utcFromCivil(").append(expression).append("))[0]");
                        this.dwContext.currentScriptContext.containsCheck = true;
                    }
                } else {
                    this.dwContext.append(methodReceiver(expression)).append(".intValue()");
                }
                break;
            case "time:Civil":
                if (this.dwContext.currentScriptContext.currentType.equals(DWUtils.NUMBER)) {
                    this.dwContext.append("time:utcToString([%s,0])".formatted(expression));
                } else {
                    DataWeaveParser.FormatOptionContext formatOption = ctx.formatOption();
                    if (this.dwContext.currentScriptContext.currentType.equals(DWUtils.STRING) &&
                            formatOption != null) {
                        if (!this.ctx.currentFileCtx.balConstructs.utilFunctions
                                .contains(DWUtils.GET_DATE_FROM_FORMATTED_STRING)) {
                            generateFormatDateTimeToDateFunctions();
                        }
                        String dateFormat = formatOption.STRING().getText();
                        this.dwContext.append("check ").append(DWUtils.GET_DATE_FROM_FORMATTED_STRING).append("(")
                                .append(expression).append(", " + dateFormat + ")");
                        this.dwContext.currentScriptContext.containsCheck = true;
                    } else {
                        appendEnsureType(expression, balType);
                    }
                }
                break;
            default:
                appendEnsureType(expression, balType);
        }
    }

    // Without parentheses, check would apply to the method call's result instead of the operand's error
    private static String methodReceiver(String expression) {
        return expression.startsWith("check ") ? "(" + expression + ")" : expression;
    }

    private void appendEnsureType(String expression, String balType) {
        this.dwContext.append(DWUtils.parenthesisNeeded(expression) ? "(" + expression + ")" : expression)
                .append(".ensureType(").append(balType).append(")");
    }

    @Override
    public Void visitUpperExpression(DataWeaveParser.UpperExpressionContext ctx) {
        if (!appendHeaderStringCall(ctx.expression(), "toUpperAscii")) {
            visit(ctx.expression());
            if (this.dwContext.currentScriptContext.exprBuilder.toString().startsWith("check payload")) {
                this.dwContext.currentScriptContext.exprBuilder.insert(0, "(");
                this.dwContext.append(").toString()");
            }
            this.dwContext.append(".toUpperAscii()");
        }
        this.dwContext.currentScriptContext.currentType = DWUtils.STRING;
        stats.record(DWConstruct.UPPER, true);
        return null;
    }

    // DataWeave's upper and lower return null for null, so a missing header stays () unless the caller needs a value
    private boolean appendHeaderStringCall(DataWeaveParser.ExpressionContext operand, String methodName) {
        Optional<HeaderCaseChain> chain = headerCaseChain(operand);
        if (chain.isEmpty()) {
            return false;
        }
        StringBuilder calls = new StringBuilder();
        for (CaseConversion conversion : chain.get().conversions()) {
            calls.append(".").append(conversion.methodName()).append("()");
            stats.record(conversion.construct(), true);
        }
        calls.append(".").append(methodName).append("()");
        visit(chain.get().header());
        if (dwContext.valueRequiredSelectors.contains(chain.get().header())) {
            dwContext.append("(%s)%s".formatted(dwContext.getExpression(), calls));
            return true;
        }
        String varName = DWUtils.VAR_PREFIX + varCount++;
        dwContext.append("(let string? %1$s = %2$s in %1$s is () ? () : %1$s%3$s)"
                .formatted(varName, dwContext.getExpression(), calls));
        return true;
    }

    @Override
    public Void visitUpperExpressionWithParentheses(DataWeaveParser.UpperExpressionWithParenthesesContext ctx) {
        if (!appendHeaderStringCall(ctx.expression(), "toUpperAscii")) {
            visit(ctx.expression());
            this.dwContext.append(".toUpperAscii()");
        }
        this.dwContext.currentScriptContext.currentType = DWUtils.STRING;
        stats.record(DWConstruct.UPPER, true);
        return null;
    }

    @Override
    public Void visitLowerExpression(DataWeaveParser.LowerExpressionContext ctx) {
        if (!appendHeaderStringCall(ctx.expression(), "toLowerAscii")) {
            visit(ctx.expression());
            this.dwContext.append(".toLowerAscii()");
        }
        this.dwContext.currentScriptContext.currentType = DWUtils.STRING;
        stats.record(DWConstruct.LOWER, true);
        return null;
    }

    @Override
    public Void visitLowerExpressionWithParentheses(DataWeaveParser.LowerExpressionWithParenthesesContext ctx) {
        if (!appendHeaderStringCall(ctx.expression(), "toLowerAscii")) {
            visit(ctx.expression());
            String expr = dwContext.getExpression();
            dwContext.append(DWUtils.parenthesisNeeded(expr) ? "(" + expr + ")" : expr);
            dwContext.append(".toLowerAscii()");
        }
        dwContext.currentScriptContext.currentType = DWUtils.STRING;
        stats.record(DWConstruct.LOWER, true);
        return null;
    }

    @Override
    public Void visitNotExpression(DataWeaveParser.NotExpressionContext ctx) {
        visit(ctx.expression());
        this.dwContext.append("!(" + dwContext.getExpression() + ")");
        stats.record(DWConstruct.LITERAL, true);
        return null;
    }

    @Override
    public Void visitNegativeExpression(DataWeaveParser.NegativeExpressionContext ctx) {
        visit(ctx.expression());
        this.dwContext.append("-" + dwContext.getExpression());
        stats.record(DWConstruct.LITERAL, true);
        return null;
    }

    @Override
    public Void visitPrimaryExpressionWrapper(DataWeaveParser.PrimaryExpressionWrapperContext ctx) {
        return visit(ctx.primaryExpression());
    }

    @Override
    public Void visitBuiltInFunctionExpression(DataWeaveParser.BuiltInFunctionExpressionContext ctx) {
        return visit(ctx.builtInFunction());
    }

    @Override
    public Void visitNowFunction(DataWeaveParser.NowFunctionContext ctx) {
        this.dwContext.currentScriptContext.currentType = DWUtils.IDENTIFIER;
        if (!this.ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.GET_CURRENT_TIME_STRING)) {
            this.ctx.currentFileCtx.balConstructs.imports.add(new Import(Constants.ORG_BALLERINA,
                    Constants.MODULE_TIME, Optional.empty()));
            this.ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_CURRENT_TIME_STRING);
            this.ctx.currentFileCtx.balConstructs.functions.add(getCurrentTimeStringFunction());
        }
        this.dwContext.append(DWUtils.GET_CURRENT_TIME_STRING).append("()");
        stats.record(DWConstruct.FUNCTION_CALL, true);
        return null;
    }

    @Override
    public Void visitSelectorExpressionWrapper(DataWeaveParser.SelectorExpressionWrapperContext ctx) {
        boolean headerAttributeAccess = isHeaderAttributeAccess(ctx.primaryExpression());
        boolean uriParamAttributeAccess = isUriParamAttributeAccess(ctx.primaryExpression());
        boolean queryParamAttributeAccess = isQueryParamAttributeAccess(ctx.primaryExpression());
        if (headerAttributeAccess && dwContext.valueRequiredSelectors.contains(ctx)) {
            contextRequestMethodCall(ctx.selectorExpression(), "getHeader");
            dwContext.addCheckExpr();
            dwContext.currentScriptContext.currentType = DWUtils.STRING;
        } else if (headerAttributeAccess) {
            StringBuilder exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
            handleAttributeHeaderAccess(ctx.primaryExpression(), ctx.selectorExpression());
            exprBuilder.append(": ())");
            dwContext.currentScriptContext.currentType = DWUtils.STRING;
        } else if (uriParamAttributeAccess) {
            StringBuilder exprBuilder = this.dwContext.currentScriptContext.exprBuilder;
            handleAttributeUriParamAccess(ctx.primaryExpression(), ctx.selectorExpression());
            exprBuilder.append(": error(\"no such uri param\"))");
        } else if (queryParamAttributeAccess) {
            handleAttributeQueryParamAccess(ctx.primaryExpression(), ctx.selectorExpression());
        } else {
            visitSelection(ctx.primaryExpression(), ctx.selectorExpression());
        }
        return null;
    }

    private void visitSelection(DataWeaveParser.PrimaryExpressionContext primaryExpression,
                                DataWeaveParser.SelectorExpressionContext selectorExpression) {
        Optional<String> varName = selectedVarName(primaryExpression, selectorExpression);
        if (varName.isPresent()) {
            dwContext.currentScriptContext.currentType = DWUtils.IDENTIFIER;
            dwContext.append(ConversionUtils.readVar(ctx, varName.get()));
            stats.record(DWConstruct.IDENTIFIER, true);
            stats.record(DWConstruct.SINGLE_VALUE_SELECTOR, true);
            return;
        }
        visit(primaryExpression);
        if (selectorExpression instanceof DataWeaveParser.SingleValueSelectorContext && readsVar(primaryExpression)) {
            // A field of an unset variable is null in DataWeave, but lax field access on nil is an error
            boolean inDefaultAccess = dwContext.inDefaultAccess;
            dwContext.inDefaultAccess = true;
            visit(selectorExpression);
            dwContext.inDefaultAccess = inDefaultAccess;
            return;
        }
        visit(selectorExpression);
    }

    private boolean readsVar(DataWeaveParser.PrimaryExpressionContext primaryExpression) {
        if (!(primaryExpression instanceof DataWeaveParser.SelectorExpressionWrapperContext selection)) {
            return false;
        }
        return selectedVarName(selection.primaryExpression(), selection.selectorExpression()).isPresent()
                || selection.selectorExpression() instanceof DataWeaveParser.SingleValueSelectorContext
                && readsVar(selection.primaryExpression());
    }

    private Optional<String> selectedVarName(DataWeaveParser.PrimaryExpressionContext primaryExpression,
                                             DataWeaveParser.SelectorExpressionContext selectorExpression) {
        if (!isVarsReference(primaryExpression)) {
            return Optional.empty();
        }
        if (selectorExpression instanceof DataWeaveParser.SingleValueSelectorContext nameSelector) {
            return Optional.of(nameSelector.IDENTIFIER().getText());
        }
        if (selectorExpression instanceof DataWeaveParser.KeySelectorContext keySelector) {
            String quotedKey = keySelector.STRING().getText();
            return Optional.of(quotedKey.substring(1, quotedKey.length() - 1));
        }
        return Optional.empty();
    }

    private boolean isVarsReference(DataWeaveParser.PrimaryExpressionContext primaryExpression) {
        return primaryExpression instanceof DataWeaveParser.IdentifierExpressionContext
                && primaryExpression.getText().equals(Constants.VARS_REF)
                && !dwContext.currentScriptContext.varNames.containsKey(Constants.VARS_REF);
    }

    @Override
    public Void visitSingleValueSelector(DataWeaveParser.SingleValueSelectorContext ctx) {
        String accessOp;
        if (dwContext.inKeyAccess) {
            accessOp = "";
        } else if (dwContext.inDefaultAccess) {
            accessOp = "?.";
        } else {
            accessOp = ".";
        }
        dwContext.append(accessOp).append(ctx.IDENTIFIER().getText());
        if (!dwContext.inKeyAccess) {
            dwContext.addCheckExpr(); // TODO: sometimes 'check' not needed
        }
        stats.record(DWConstruct.SINGLE_VALUE_SELECTOR, true);
        return null;
    }

    @Override
    public Void visitKeySelector(DataWeaveParser.KeySelectorContext ctx) {
        assert dwContext.inKeyAccess;
        String quotedKey = ctx.STRING().getText();
        dwContext.append(quotedKey.substring(1, quotedKey.length() - 1));
        stats.record(DWConstruct.SINGLE_VALUE_SELECTOR, true);
        return null;
    }

    @Override
    public Void visitMultiValueSelector(DataWeaveParser.MultiValueSelectorContext ctx) {
        stats.record(DWConstruct.MULTI_VALUE_SELECTOR, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitDescendantsSelector(DataWeaveParser.DescendantsSelectorContext ctx) {
        stats.record(DWConstruct.DESCENDANT_SELECTOR, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitIndexedSelector(DataWeaveParser.IndexedSelectorContext ctx) {
        dwContext.append("[");
        visit(ctx.expression());
        dwContext.append("]");
        stats.record(DWConstruct.INDEXED_SELECTOR, true);
        return null;
    }

    @Override
    public Void visitAttributeSelector(DataWeaveParser.AttributeSelectorContext ctx) {
        stats.record(DWConstruct.ATTRIBUTE_SELECTOR, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitExistenceQuerySelector(DataWeaveParser.ExistenceQuerySelectorContext ctx) {
        stats.record(DWConstruct.EXISTENCE_QUERY_SELECTOR, false);
        dwContext.addUnsupportedComment(ctx.getText());
        return null;
    }

    @Override
    public Void visitIdentifierExpression(DataWeaveParser.IdentifierExpressionContext ctx) {
        this.dwContext.currentScriptContext.currentType = DWUtils.IDENTIFIER;
        stats.record(DWConstruct.IDENTIFIER, true);
        String identifier = ctx.IDENTIFIER().getText();
        if (identifier.equals(DWUtils.DW_NOW_IDENTIFIER)) {
            if (!this.ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.GET_CURRENT_TIME_STRING)) {
                this.ctx.currentFileCtx.balConstructs.imports.add(new Import(Constants.ORG_BALLERINA,
                        Constants.MODULE_TIME, Optional.empty()));
                this.ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_CURRENT_TIME_STRING);
                this.ctx.currentFileCtx.balConstructs.functions.add(getCurrentTimeStringFunction());
            }
            this.dwContext.append(DWUtils.GET_CURRENT_TIME_STRING).append("()");
            return null;
        }
        if (this.dwContext.currentScriptContext.varNames.containsKey(identifier)) {
            this.dwContext.append(this.dwContext.currentScriptContext.varNames.get(identifier));
            return null;
        }
        if (identifier.equals(Constants.CORRELATION_ID_REF)) {
            this.dwContext.append(Constants.CORRELATION_ID_FIELD_ACCESS);
            return null;
        }
        if (identifier.equals(Constants.VARS_REF)) {
            this.ctx.projectCtx.readsVarsContainer = true;
            this.dwContext.append(Constants.VARS_FIELD_ACCESS);
            return null;
        }
        if (identifier.equals(DWUtils.DW_PAYLOAD_IDENTIFIER)) {
            if (!dwContext.referringToPayload) {
                dwContext.currentScriptContext.letVariables.add(
                        new DWContext.LetVariableDeclaration(DWUtils.DW_PAYLOAD_IDENTIFIER,
                                "check ctx.%s.cloneWithType()".formatted(DWUtils.DW_PAYLOAD_IDENTIFIER), "json"));
                dwContext.currentScriptContext.currentType = DWUtils.PAYLOAD;
                dwContext.currentScriptContext.containsCheck = true;
                dwContext.referringToPayload = true;
            }
        }
        this.dwContext.append(identifier);
        return null;
    }

    @Override
    public Void visitValueIdentifierExpression(DataWeaveParser.ValueIdentifierExpressionContext ctx) {
        this.dwContext.append(this.dwContext.commonArgs.get(DWUtils.DW_VALUE_IDENTIFIER));
        stats.record(DWConstruct.IDENTIFIER, true);
        return null;
    }

    @Override
    public Void visitIndexIdentifierExpression(DataWeaveParser.IndexIdentifierExpressionContext ctx) {
        this.dwContext.append(this.dwContext.currentScriptContext.varNames.get(
                DWUtils.DW_INDEX_IDENTIFIER))
                .append(".indexOf(").append(DWUtils.ELEMENT_ARG).append(")");
        stats.record(DWConstruct.IDENTIFIER, true);
        return null;
    }

    @Override
    public Void visitIfElseCondition(DataWeaveParser.IfElseConditionContext ctx) {
        List<DataWeaveParser.ExpressionContext> expressions = ctx.expression();

        if (expressions.size() < 2) {
            throw new RuntimeException("Invalid if condition structure - need at least condition and result");
        }

        IfStatementBuilder builder = new IfStatementBuilder();
        String varName = DWUtils.VAR_PREFIX + varCount++;
        builder.resultVar = varName;

        dwContext.currentScriptContext.addStatement(new BallerinaStatement(
                dwContext.currentScriptContext.outputType + " " + varName + ";"));

        // First IF: condition and result
        visit(expressions.get(0)); // IF condition
        String ifCondition = dwContext.getExpression();
        visit(expressions.get(1)); // IF result
        String ifResult = dwContext.getExpression();

        builder.setIfCondition(new Expression.BallerinaExpression(ifCondition));
        builder.addIfBody(new BallerinaStatement(varName + " = " + ifResult + ";"));

        // Process ELSE IF clauses (pairs of condition and result)
        int i = 2;
        while (i < expressions.size() - 1) {
            visit(expressions.get(i)); // ELSE IF condition
            String elseIfCondition = dwContext.getExpression();
            visit(expressions.get(i + 1)); // ELSE IF result
            String elseIfResult = dwContext.getExpression();

            List<Statement> statements = new ArrayList<>();
            statements.add(new BallerinaStatement(varName + " = " + elseIfResult + ";"));
            builder.addElseIfClause(new Expression.BallerinaExpression(elseIfCondition), statements);

            i += 2;
        }

        // Final ELSE clause (if present)
        if (i == expressions.size() - 1) {
            visit(expressions.get(i)); // ELSE result
            builder.addElseBody(new BallerinaStatement(varName + " = " + dwContext.getExpression() + ";"));
        }

        dwContext.currentScriptContext.addStatement(builder.getStatement());
        dwContext.append(" " + varName);
        stats.record(DWConstruct.CONDITIONAL, true);
        return null;
    }

    // Helper methods
    private void generateFormatDateTimeToDateFunctions() {
        this.ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_JAVA));

        if (!ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.GET_DATE_TIME_FORMATTER)) {
            generateGetDateTimeFormatter();
        }

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.PARSE_DATE_TIME);
        ExternFunctionBody body = new ExternFunctionBody("java.time.LocalDateTime",
                Optional.of("parse"), "@java:Method", Optional.of(List.of("java.lang.CharSequence",
                        "java.time.format.DateTimeFormatter")));
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.PARSE_DATE_TIME,
                List.of(new Parameter("date", BAL_HANDLE_TYPE),
                        new Parameter("formatter", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)), body));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.TO_INSTANT);
        body = new ExternFunctionBody("java.time.LocalDateTime",
                Optional.empty(), "@java:Method",
                Optional.of(List.of("java.time.ZoneOffset")));
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.TO_INSTANT,
                List.of(new Parameter("localDateTime", BAL_HANDLE_TYPE),
                        new Parameter("zoneOffset", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)), body));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.UTC_ZONE_OFFSET);
        body = new ExternFunctionBody("java.time.ZoneOffset",
                Optional.of("UTC"), "@java:FieldGet", Optional.empty());
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.UTC_ZONE_OFFSET,
                List.of(), Optional.of(typeFrom(LexerTerminals.HANDLE)), body));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_DATE_FROM_FORMATTED_STRING);
        Function dateFromFormattedString = getGetDateFromFormattedString();
        ctx.currentFileCtx.balConstructs.functions.add(dateFromFormattedString);
    }

    private static Function getGetDateFromFormattedString() {
        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("dateString", BAL_STRING_TYPE, Optional.empty()));
        params.add(new Parameter("format", BAL_STRING_TYPE, Optional.empty()));
        List<Statement> statements = new ArrayList<>();
        statements.add(new BallerinaStatement("handle localDateTime = " +
                "parseDateTime(java:fromString(dateString), getDateTimeFormatter(java:fromString(format)));"));
        statements.add(new BallerinaStatement("return check time:utcFromString(" +
                "toInstant(localDateTime, UTC()).toString());"));
        return new Function(Optional.of("public"),
                DWUtils.GET_DATE_FROM_FORMATTED_STRING, params, Optional.of(typeFrom("time:Utc|error")),
                new BlockFunctionBody(statements));
    }

    private Function generateFormatDateTimeToStringFunctions() {
        this.ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_JAVA, Optional.empty()));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.FORMAT_DATE_TIME);
        ExternFunctionBody body = new ExternFunctionBody("java.time.LocalDateTime",
                Optional.empty(), "@java:Method", Optional.empty());
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.FORMAT_DATE_TIME,
                List.of(new Parameter("dateTime", BAL_HANDLE_TYPE),
                        new Parameter("formatter", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)), body));

        if (!ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.GET_DATE_TIME_FORMATTER)) {
            generateGetDateTimeFormatter();
        }

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_ZONE_ID);
        body = new ExternFunctionBody("java.time.ZoneId",
                Optional.of("of"), "@java:Method", Optional.of(List.of("java.lang.String")));
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.GET_ZONE_ID,
                List.of(new Parameter("zoneId", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)),
                body));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_DATE_TIME);
        body = new ExternFunctionBody("java.time.LocalDateTime",
                Optional.of("ofInstant"), "@java:Method", Optional.of(List.of("java.time.Instant",
                        "java.time.ZoneId")));
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.GET_DATE_TIME,
                List.of(new Parameter("instant", BAL_HANDLE_TYPE),
                        new Parameter("zoneId", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)), body));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.PARSE_INSTANT);
        body = new ExternFunctionBody("java.time.Instant",
                Optional.of("parse"), "@java:Method", Optional.empty());
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"), DWUtils.PARSE_INSTANT,
                List.of(new Parameter("instant", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)), body));

        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_FORMATTED_STRING_FROM_DATE);
        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("dateString", BAL_STRING_TYPE));
        params.add(new Parameter("format", BAL_STRING_TYPE));
        List<Statement> statements = new ArrayList<>();
        statements.add(new BallerinaStatement("handle localDateTime = " +
                "getDateTime(parseInstant(java:fromString(dateString)), \n" +
                "    getZoneId(java:fromString(\"UTC\")));"));
        statements.add(new BallerinaStatement("return formatDateTime(localDateTime, " +
                "getDateTimeFormatter(java:fromString(format))).toString();"));
        return new Function(Optional.of("public"), DWUtils.GET_FORMATTED_STRING_FROM_DATE,
                params, Optional.of(typeFrom(LexerTerminals.STRING)), new BlockFunctionBody(statements));
    }

    private void generateGetDateTimeFormatter() {
        ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_DATE_TIME_FORMATTER);
        ExternFunctionBody body = new ExternFunctionBody(
                "java.time.format.DateTimeFormatter",
                Optional.of("ofPattern"), "@java:Method", Optional.of(List.of("java.lang.String")));
        ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"),
                DWUtils.GET_DATE_TIME_FORMATTER,
                List.of(new Parameter("format", BAL_HANDLE_TYPE)),
                Optional.of(typeFrom(LexerTerminals.HANDLE)), body));
    }

    private Function getIntToStringFunction() {
        if (!ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.NEW_DECIMAL_FORMAT)) {
            ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.NEW_DECIMAL_FORMAT);
            ExternFunctionBody body = new ExternFunctionBody("java.text.DecimalFormat",
                    Optional.empty(), "@java:Constructor", Optional.empty());
            ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"),
                    DWUtils.NEW_DECIMAL_FORMAT,
                    List.of(new Parameter("format", BAL_HANDLE_TYPE)),
                    Optional.of(typeFrom(LexerTerminals.HANDLE)), body));
        }
        if (!ctx.currentFileCtx.balConstructs.utilFunctions.contains(DWUtils.GET_FORMATTED_STRING_FROM_NUMBER)) {
            ctx.currentFileCtx.balConstructs.utilFunctions.add(DWUtils.GET_FORMATTED_STRING_FROM_NUMBER);
            ExternFunctionBody body = new ExternFunctionBody("java.text.NumberFormat",
                    Optional.of("format"), "@java:Method", Optional.of(List.of("long")));
            ctx.currentFileCtx.balConstructs.functions.add(new Function(Optional.of("public"),
                    DWUtils.GET_FORMATTED_STRING_FROM_NUMBER,
                    List.of(new Parameter("formatObject", BAL_HANDLE_TYPE),
                            new Parameter("value", BAL_INT_TYPE,
                                    Optional.empty())),
                    Optional.of(typeFrom(LexerTerminals.HANDLE)), body));
        }
        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("intValue", BAL_INT_TYPE));
        params.add(new Parameter("format", BAL_STRING_TYPE));
        List<Statement> statements = new ArrayList<>();
        statements.add(
                new BallerinaStatement("handle formatObj = " + DWUtils.NEW_DECIMAL_FORMAT +
                        "(java:fromString(format));"));
        statements.add(new BallerinaStatement("handle stringResult = " +
                DWUtils.GET_FORMATTED_STRING_FROM_NUMBER + "(formatObj, intValue);"));
        statements.add(new BallerinaStatement("return stringResult.toString();"));
        return new Function(Optional.of("public"), DWUtils.INT_TO_STRING, params,
                Optional.of(typeFrom(LexerTerminals.STRING)), new BlockFunctionBody(statements));
    }

    private Function getCurrentTimeStringFunction() {
        return new Function(Optional.of("public"), DWUtils.GET_CURRENT_TIME_STRING, new ArrayList<>(),
                Optional.of(typeFrom(LexerTerminals.STRING)), new BlockFunctionBody(List.of(
                        new BallerinaStatement("return time:utcToString(time:utcNow());"))));
    }

    @Override
    public Void visitTerminal(TerminalNode terminalNode) {
        return null;
    }

    @Override
    public Void visitErrorNode(ErrorNode errorNode) {
        return null;
    }

}
