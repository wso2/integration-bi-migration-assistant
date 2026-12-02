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
import mule.v4.Constants;
import mule.v4.Context;
import mule.v4.ConversionUtils;
import mule.v4.dataweave.parser.DataWeaveLexer;
import mule.v4.dataweave.parser.DataWeaveParser;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.tree.ParseTree;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;

import static common.BallerinaModel.Statement;
import static common.ConversionUtils.stmtFrom;
import static mule.v4.model.MuleModel.SetPayloadElement;
import static mule.v4.model.MuleModel.SetVariableElement;
import static mule.v4.model.MuleModel.TransformMessageElement;

public class DWReader {

    public static ParseTree readDWScriptFromFile(String filePath, DWContext context) throws DWCodeGenException {
        try {
            return readDWScriptFromFileInner(filePath, context);
        } catch (Exception e) {
            throw new DWCodeGenException(filePath, e);
        }
    }

    private static ParseTree readDWScriptFromFileInner(String filePath, DWContext context)
            throws IOException, DWCodeGenException {
        Path path = Paths.get(filePath);
        if (Files.exists(path) && Files.isRegularFile(path)) {
            return parseFromFile(path, context);
        }
        InputStream inputStream = DWReader.class.getClassLoader().getResourceAsStream(filePath);
        if (inputStream != null) {
            return parseFromStream(inputStream, filePath, context);
        }
        throw new IOException("File not found: " + filePath);
    }

    private static ParseTree parseFromFile(Path path, DWContext context) throws IOException, DWCodeGenException {
        if (!path.toString().toLowerCase().endsWith(".dwl")) {
            throw new IOException("Invalid file type. Expected a .dwl file: " + path);
        }
        String script = Files.readString(path, StandardCharsets.UTF_8);
        return parseScript(script, context);
    }

    private static ParseTree parseFromStream(InputStream inputStream, String filePath, DWContext context)
            throws IOException, DWCodeGenException {
        String script = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        return parseScript(script, context);
    }

    private static ParseTree parseScript(String script, DWContext context) throws DWCodeGenException {
        DataWeaveLexer lexer = new DataWeaveLexer(CharStreams.fromString(script));
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        DataWeaveParser parser = new DataWeaveParser(tokens);

        parser.removeErrorListeners();
        lexer.removeErrorListeners();

        DWParserErrorListener errorListener = new DWParserErrorListener();
        parser.addErrorListener(errorListener);
        lexer.addErrorListener(errorListener);

        ParseTree tree = parser.script();

        if (errorListener.hasErrors()) {
            String errors = errorListener.getErrors();
            context.currentScriptContext.errors.add(errors);
            throw new DWCodeGenException(errors);
        }
        return tree;
    }

    public static void processDWElements(List<TransformMessageElement> children, Context ctx,
                                         List<Statement> statementList) throws DWCodeGenException {
        processDWElements(children, ctx, statementList, "_dwMethod");
    }

    public static void processDWElements(List<TransformMessageElement> children, Context ctx,
                                         List<Statement> statementList, String namePrefix) throws DWCodeGenException {
        try {
            processDWElementsInner(children, ctx, statementList, namePrefix);
        } catch (DWCodeGenException e) {
            throw e;
        } catch (Exception e) {
            throw new DWCodeGenException(resolveScriptIdentifier(ctx), e);
        }
    }

    private static void processDWElementsInner(List<TransformMessageElement> children, Context ctx,
                                               List<Statement> statementList,
                                               String namePrefix) throws DWCodeGenException {
        DWContext context = new DWContext(ctx, statementList);
        for (TransformMessageElement child : children) {
            switch (child.kind()) {
                case DW_SET_PAYLOAD:
                    SetPayloadElement setPayloadElement = (SetPayloadElement) child;
                    addStatementToList(setPayloadElement.script(), setPayloadElement.resource(),
                            context, ctx, DWUtils.DATAWEAVE_OUTPUT_VARIABLE_NAME, statementList, namePrefix);
                    statementList.add(stmtFrom("%s.payload = %s;".formatted(Constants.CONTEXT_REFERENCE,
                            DWUtils.DATAWEAVE_OUTPUT_VARIABLE_NAME)));
                    break;
                case DW_SET_VARIABLE:
                    addSetVariableStatement((SetVariableElement) child, context, ctx, statementList, namePrefix);
                    break;
                default:
                    ctx.migrationMetrics.failedBlocks.add(child.toString());
                    statementList.add(new BallerinaStatement(
                            ConversionUtils.wrapElementInUnsupportedBlockComment(child.toString())));
                    break;
            }
        }
    }

    private static String resolveScriptIdentifier(Context ctx) {
        if (ctx != null && ctx.currentFileCtx != null && ctx.currentFileCtx.filePath != null) {
            return ctx.currentFileCtx.filePath;
        }
        return "<unknown-dataweave-script>";
    }

    private static void addStatementToList(String script, String resourcePath,
                                           DWContext context,
                                           Context ctx,
                                           String varName,
                                           List<Statement> statementList,
                                           String namePrefix) throws DWCodeGenException {
        String funcStatement = getFunctionStatement(script, resourcePath, context, ctx, varName, namePrefix);
        statementList.add(new BallerinaStatement(funcStatement));
        ctx.projectCtx.redeclareVarWrite(varName, context.currentScriptContext.outputType);
        statementList.add(stmtFrom(
                "%s.%s = %s;".formatted(Constants.VARS_FIELD_ACCESS, varName, varName)));
        context.clearScript();
    }

    // Assigning straight to the vars field avoids a staging local, which could clash with names already in scope
    // (e.g. a resource path param of the same name).
    private static void addSetVariableStatement(SetVariableElement setVariableElement, DWContext context,
                                                Context ctx, List<Statement> statementList,
                                                String namePrefix) throws DWCodeGenException {
        String varName = ConversionUtils.convertToBalIdentifier(setVariableElement.variableName());
        statementList.add(new BallerinaStatement(getFunctionStatement(setVariableElement.script(),
                setVariableElement.resource(), context, ctx, Constants.VARS_FIELD_ACCESS + "." + varName,
                namePrefix, false)));
        ctx.projectCtx.redeclareVarWrite(varName, context.currentScriptContext.outputType);
        context.clearScript();
    }

    /**
     * Converts an inline DataWeave script into a Ballerina variable declaration statement.
     *
     * @return the generated statement together with the Ballerina type the script's output directive maps to
     */
    @NotNull
    public static InlineDWScript processInlineDWScript(String script, Context ctx, List<Statement> statementList,
                                                       String varName, String namePrefix) throws DWCodeGenException {
        DWContext context = new DWContext(ctx, statementList);
        String statement = getFunctionStatement(script, null, context, ctx, varName, namePrefix);
        return new InlineDWScript(statement, context.currentScriptContext.outputType);
    }

    public record InlineDWScript(String statement, String outputType) {
        public InlineDWScript {
            assert statement != null : "Statement cannot be null";
            assert outputType != null : "Output type cannot be null";
        }
    }

    static String getFunctionStatement(String script, String resourcePath, DWContext context,
                                               Context ctx, String varName,
                                               String namePrefix) throws DWCodeGenException {
        return getFunctionStatement(script, resourcePath, context, ctx, varName, namePrefix, true);
    }

    @NotNull
    private static String getFunctionStatement(String script, String resourcePath, DWContext context, Context ctx,
                                               String target, String namePrefix,
                                               boolean declare) throws DWCodeGenException {
        if (script != null) {
            ParseTree tree;
            try {
                tree = parseScript(script, context);
            } catch (DWCodeGenException e) {
                ctx.migrationMetrics.dwConversionStats.recordParseFailure(countDWBodyLines(script), script);
                return ConversionUtils.wrapElementInTodoComment(script, "DATAWEAVE PARSING FAILED.",
                        "Error details: " + e.getScriptIdentifier());
            }

            BallerinaVisitor visitor = new BallerinaVisitor(context, ctx, ctx.migrationMetrics.dwConversionStats,
                    namePrefix, ctx.projectCtx.counters.dwFunctionPrefixCounters);
            visitor.visit(tree);
            if (context.functionNames.isEmpty()) {
                return declarationOnlyScriptTodo(script, ctx);
            }
            context.currentScriptContext.funcName = context.functionNames.getLast();
            return buildStatement(context, target, declare);
        }
        if (context.scriptCache.containsKey(resourcePath)) {
            context.currentScriptContext = context.scriptCache.get(resourcePath);
            return buildStatement(context, target, declare);
        }
        String resolvedPath = resolveResourcePath(resourcePath, ctx);
        String fileScript;
        try {
            fileScript = readDWScriptFromFile(resolvedPath);
        } catch (DWCodeGenException e) {
            ctx.migrationMetrics.dwConversionStats.record(DWConstruct.MISSING_SCRIPT, false);
            ctx.migrationMetrics.dwConversionStats.addMissingScriptLineEstimate();
            ctx.migrationMetrics.dwConversionStats.failedDWExpressions
                    .add("// DataWeave script not found: " + resolvedPath);
            return ConversionUtils.wrapElementInTodoComment(resolvedPath, "DATAWEAVE FILE NOT FOUND.");
        }
        ParseTree tree;
        try {
            tree = parseScript(fileScript, context);
        } catch (DWCodeGenException e) {
            ctx.migrationMetrics.dwConversionStats.recordParseFailure(countDWBodyLines(fileScript), fileScript);
            return ConversionUtils.wrapElementInTodoComment(fileScript, "DATAWEAVE PARSING FAILED.",
                    "Error details: " + e.getScriptIdentifier());
        }
        BallerinaVisitor visitor = new BallerinaVisitor(context, ctx, ctx.migrationMetrics.dwConversionStats,
                namePrefix, ctx.projectCtx.counters.dwFunctionPrefixCounters);
        visitor.visit(tree);
        if (context.functionNames.isEmpty()) {
            return declarationOnlyScriptTodo(fileScript, ctx);
        }
        context.currentScriptContext.funcName = context.functionNames.getLast();
        context.scriptCache.put(resourcePath, context.currentScriptContext);
        return buildStatement(context, target, declare);
    }

    @NotNull
    private static String resolveResourcePath(String resourcePath, Context ctx) {
        String relativePath = stripClasspathPrefix(resourcePath);
        if (!Paths.get(relativePath).isAbsolute()) {
            Optional<Path> resourcesDir = ctx.getMuleResourcesDir();
            if (resourcesDir.isPresent()) {
                Path candidate = resourcesDir.get().resolve(relativePath);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toString();
                }
            }
        }
        return resourcePath.replace(Constants.CLASSPATH, Constants.CLASSPATH_DIR);
    }

    @NotNull
    private static String stripClasspathPrefix(String resourcePath) {
        if (!resourcePath.startsWith(Constants.CLASSPATH)) {
            return resourcePath;
        }
        String path = resourcePath.substring(Constants.CLASSPATH.length());
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        return path;
    }

    private static int countDWBodyLines(String script) {
        return (int) script.lines()
                .filter(l -> !l.trim().startsWith("%dw") && !l.trim().equals("---"))
                .count();
    }

    private static String readDWScriptFromFile(String filePath) throws DWCodeGenException {
        try {
            Path path = Paths.get(filePath);
            if (Files.exists(path) && Files.isRegularFile(path)) {
                if (!filePath.toLowerCase().endsWith(".dwl")) {
                    throw new IOException("Invalid file type. Expected a .dwl file: " + filePath);
                }
                return Files.readString(path, StandardCharsets.UTF_8);
            }
            try (InputStream inputStream = DWReader.class.getClassLoader().getResourceAsStream(filePath)) {
                if (inputStream != null) {
                    return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            throw new IOException("File not found: " + filePath);
        } catch (IOException e) {
            throw new DWCodeGenException(filePath, e);
        }
    }

    @NotNull
    private static String declarationOnlyScriptTodo(String script, Context ctx) {
        ctx.migrationMetrics.dwConversionStats.record(DWConstruct.UNSUPPORTED, false);
        return ConversionUtils.wrapElementInTodoComment(script,
                "DATAWEAVE SCRIPT DECLARES NO TRANSFORMATION BODY.");
    }

    private static String buildStatement(DWContext context, String target, boolean declare) {
        boolean isOutputVar = target.equals(DWUtils.DATAWEAVE_OUTPUT_VARIABLE_NAME);
        StringBuilder statement = new StringBuilder();
        if (declare && isOutputVar && !context.isOutputVarSet) {
            context.isOutputVarSet = true;
            statement.append(context.currentScriptContext.outputType).append(" ");
        } else if (declare && !isOutputVar) {
            statement.append(context.currentScriptContext.outputType).append(" ");
        }
        statement.append(target).append(" = ");
        if (context.currentScriptContext.containsCheck) {
            statement.append("check ");
        }
        String paramsString = DWUtils.getParamsString(Constants.FUNC_PARAMS_WITH_CONTEXT);
        statement.append(context.functionNames.getLast())
                .append("(")
                .append(paramsString)
                .append(");");
        return statement.toString();
    }
}
