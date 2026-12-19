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

import common.BallerinaModel;
import common.BallerinaModel.Expression.StringConstant;
import common.BallerinaModel.Statement.ForeachStatement;
import common.BallerinaModel.Statement.ForkStatement;
import mule.v4.Constants;
import mule.v4.Context;
import mule.v4.ConversionUtils;
import mule.v4.dataweave.converter.DWCodeGenException;
import mule.v4.dataweave.converter.DWReader;
import mule.v4.dataweave.converter.DWUtils;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static common.BallerinaModel.BlockFunctionBody;
import static common.BallerinaModel.Expression.BallerinaExpression;
import static common.BallerinaModel.Function;
import static common.BallerinaModel.Import;
import static common.BallerinaModel.ModuleTypeDef;
import static common.BallerinaModel.OnFailClause;
import static common.BallerinaModel.Parameter;
import static common.BallerinaModel.Statement;
import static common.BallerinaModel.Statement.BallerinaStatement;
import static common.BallerinaModel.Statement.DoStatement;
import static common.BallerinaModel.Statement.ElseIfClause;
import static common.BallerinaModel.Statement.IfElseStatement;
import static common.BallerinaModel.Statement.NamedWorkerDecl;
import static common.BallerinaModel.TypeBindingPattern;
import static common.ConversionUtils.exprFrom;
import static common.ConversionUtils.stmtFrom;
import static common.ConversionUtils.typeFrom;
import static mule.common.JsonPayloadLiteral.isJsonMimeType;
import static mule.common.JsonPayloadLiteral.isJsonText;
import static mule.common.JsonPayloadLiteral.isPlainText;
import static mule.common.JsonPayloadLiteral.toBalStringLiteral;
import static mule.common.JsonPayloadLiteral.toBalJsonLiteral;
import static mule.v4.Constants.BAL_ERROR_TYPE;
import static mule.v4.Constants.FUNC_NAME_ASYC_TEMPLATE;
import static mule.v4.Constants.JMS_CONNECTION_TYPE;
import static mule.v4.Constants.JMS_MAP_MESSAGE_TYPE;
import static mule.v4.Constants.JMS_MESSAGE_PRODUCER_TYPE;
import static mule.v4.Constants.JMS_MESSAGE_TYPE;
import static mule.v4.Constants.JMS_SESSION_TYPE;
import static mule.v4.ConversionUtils.convertMuleExprToBal;
import static mule.v4.ConversionUtils.convertMuleExprToBalStringLiteral;
import static mule.v4.ConversionUtils.convertToUnsupportedTODO;
import static mule.v4.ConversionUtils.genQueryParam;
import static mule.v4.ConversionUtils.getBallerinaClientResourcePath;
import static mule.v4.ConversionUtils.inferTypeFromBalExpr;
import static mule.v4.MuleToBalConverter.getJmsConnectionConfig;
import static mule.v4.converter.MELConverter.convertMELToBal;
import static mule.v4.converter.MuleConfigConverter.ConversionResult.FailClauseResult;
import static mule.v4.converter.MuleConfigConverter.ConversionResult.WorkerStatementResult;
import static mule.v4.model.MuleModel.AnypointMqAck;
import static mule.v4.model.MuleModel.AnypointMqPublish;
import static mule.v4.model.MuleModel.ApiKitRouter;
import static mule.v4.model.MuleModel.Async;
import static mule.v4.model.MuleModel.Choice;
import static mule.v4.model.MuleModel.Database;
import static mule.v4.model.MuleModel.Enricher;
import static mule.v4.model.MuleModel.ErrorHandler;
import static mule.v4.model.MuleModel.ErrorHandlerRecord;
import static mule.v4.model.MuleModel.FirstSuccessful;
import static mule.v4.model.MuleModel.Foreach;
import static mule.v4.model.MuleModel.OnErrorContinue;
import static mule.v4.model.MuleModel.OnErrorPropagate;
import static mule.v4.model.MuleModel.ExpressionComponent;
import static mule.v4.model.MuleModel.FlowReference;
import static mule.v4.model.MuleModel.HTTPRequestConfig;
import static mule.v4.model.MuleModel.HttpRequest;
import static mule.v4.model.MuleModel.Kind;
import static mule.v4.model.MuleModel.LogLevel;
import static mule.v4.model.MuleModel.Logger;
import static mule.v4.model.MuleModel.MuleRecord;
import static mule.v4.model.MuleModel.ObjectToJson;
import static mule.v4.model.MuleModel.ObjectToString;
import static mule.v4.model.MuleModel.Payload;
import static mule.v4.model.MuleModel.RaiseError;
import static mule.v4.model.MuleModel.RemoveVariable;
import static mule.v4.model.MuleModel.Route;
import static mule.v4.model.MuleModel.ScatterGather;
import static mule.v4.model.MuleModel.SetVariable;
import static mule.v4.model.MuleModel.TransformMessage;
import static mule.v4.model.MuleModel.Try;
import static mule.v4.model.MuleModel.UnsupportedBlock;
import static mule.v4.model.MuleModel.VMPublish;
import static mule.v4.model.MuleModel.WhenInChoice;

public class MuleConfigConverter {

    private static final String RESPONSE_HEADER_VALUES_VAR = "responseHeaderValues";
    private static final String RESPONSE_HEADERS_VAR = "responseHeaders";
    private static final String HEADER_NAME_VAR = "headerName";
    private static final String HEADER_VALUE_VAR = "headerValue";
    private static final String REQUEST_URI_PARAMS_VAR = "uriParams";
    /**
     * Names the statements that write {@code http:headers} to a response declare in the resource body.
     */
    public static final Set<String> HTTP_RESPONSE_HEADER_VARS = Set.of(RESPONSE_HEADER_VALUES_VAR,
            RESPONSE_HEADERS_VAR, HEADER_NAME_VAR, HEADER_VALUE_VAR);

    // Errors Ballerina raises when it rejects a request on its own, which the APIkit router reported as these types
    private static final Map<String, List<String>> APIKIT_REQUEST_ERRORS = Map.of(
            "APIKIT:BAD_REQUEST", List.of("http:HeaderBindingError", "http:QueryParameterBindingError",
                    "http:PathParameterBindingError", "http:PayloadBindingError", "http:HeaderValidationError",
                    "http:QueryParameterValidationError", "http:PayloadValidationError"),
            "APIKIT:NOT_FOUND", List.of("http:ResourceNotFoundError"),
            "APIKIT:METHOD_NOT_ALLOWED", List.of("http:ResourceMethodNotAllowedError"),
            "APIKIT:NOT_ACCEPTABLE", List.of("http:RequestNotAcceptableError"),
            "APIKIT:UNSUPPORTED_MEDIA_TYPE", List.of("http:UnsupportedRequestMediaTypeError"));

    // Statuses for which Mule's http:request raises these types, which the converted request reports as an
    // HttpResponseError with that status
    private static final Map<String, List<Integer>> HTTP_RESPONSE_ERROR_STATUS_CODES = Map.ofEntries(
            Map.entry("HTTP:MULTIPLE_CHOICES", List.of(300)),
            Map.entry("HTTP:MOVED_PERMANENTLY", List.of(301)),
            Map.entry("HTTP:MOVED_TEMPORARILY", List.of(302)),
            Map.entry("HTTP:SEE_OTHER", List.of(303)),
            Map.entry("HTTP:NOT_MODIFIED", List.of(304)),
            Map.entry("HTTP:BAD_REQUEST", List.of(400)),
            Map.entry("HTTP:UNAUTHORIZED", List.of(401)),
            Map.entry("HTTP:FORBIDDEN", List.of(403)),
            Map.entry("HTTP:CLIENT_SECURITY", List.of(401, 403)),
            Map.entry("MULE:CLIENT_SECURITY", List.of(401, 403)),
            Map.entry("MULE:SECURITY", List.of(401, 403)),
            Map.entry("HTTP:NOT_FOUND", List.of(404)),
            Map.entry("HTTP:METHOD_NOT_ALLOWED", List.of(405)),
            Map.entry("HTTP:NOT_ACCEPTABLE", List.of(406)),
            Map.entry("HTTP:UNSUPPORTED_MEDIA_TYPE", List.of(415)),
            Map.entry("HTTP:TOO_MANY_REQUESTS", List.of(429)),
            Map.entry("HTTP:INTERNAL_SERVER_ERROR", List.of(500)),
            Map.entry("HTTP:BAD_GATEWAY", List.of(502)),
            Map.entry("HTTP:SERVICE_UNAVAILABLE", List.of(503)),
            Map.entry("HTTP:GATEWAY_TIMEOUT", List.of(504)));

    private static final Pattern VARS_REFERENCE_PATTERN =
            Pattern.compile(Pattern.quote(Constants.VARS_FIELD_ACCESS) + "\\??\\.(\\w+)");

    /**
     * Result of converting a Mule record.
     */
    public sealed interface ConversionResult {
        record WorkerStatementResult(List<Statement> statements,
                                     List<NamedWorkerDecl> workers) implements ConversionResult {
            public WorkerStatementResult(List<Statement> statements) {
                this(statements, List.of());
            }
        }

        record FailClauseResult(OnFailClause onFailClause) implements ConversionResult {
        }
    }

    public static List<Statement> convertTopLevelMuleBlocks(Context ctx, List<MuleRecord> flowBlocks) {
        // Add function body statements
        List<Statement> body = new ArrayList<>();
        List<Statement> workers = new ArrayList<>();

        // Read flow blocks
        for (MuleRecord record : flowBlocks) {
            ConversionResult result;
            try {
                result = convertMuleBlock(ctx, record);
            } catch (Exception e) {
                ctx.logger.logSevere("Unexpected conversion error while trying to convert block %s skipping".formatted(
                        record.kind()));
                continue;
            }
            if (result instanceof WorkerStatementResult(List<Statement> stmtList, List<NamedWorkerDecl> workerList)) {
                workers.addAll(workerList);
                body.addAll(stmtList);
            } else if (result instanceof FailClauseResult(OnFailClause onFailClause)) {
                body = new ArrayList<>(Collections.singletonList(new DoStatement(body, onFailClause)));
            } else {
                throw new IllegalStateException("Unexpected conversion result: " + result);
            }
        }

        workers.addAll(body);
        return workers;
    }

    /**
     * Converts the records of an error handler to an if-else statement that runs the first record matching the error.
     *
     * @param ctx               the conversion context
     * @param errHandlerRecords the records of the error handler
     * @param failsUnmatched    whether an error that no record matches is failed with, as Mule propagates it, which
     *                          needs statements that can fail
     * @return the converted statements
     */
    public static List<Statement> convertErrorHandlerRecords(Context ctx, List<ErrorHandlerRecord> errHandlerRecords,
                                                             boolean failsUnmatched) {
        if (errHandlerRecords.isEmpty()) {
            return Collections.emptyList();
        } else if (errHandlerRecords.size() == 1) {
            return convertMuleRegularBlock(ctx, errHandlerRecords.getFirst()).statements();
        }

        ErrorHandlerRecord firstErrRec = errHandlerRecords.getFirst();
        BallerinaExpression ifCondition = getErrorHandlerRecCondition(ctx, firstErrRec);
        List<Statement> ifBody = convertMuleRegularBlock(ctx, firstErrRec).statements();

        List<ElseIfClause> elseIfClauses = new ArrayList<>();
        for (int i = 1; i < errHandlerRecords.size() - 1; i++) {
            ErrorHandlerRecord errRec = errHandlerRecords.get(i);
            List<Statement> elseIfBody = convertMuleRegularBlock(ctx, errRec).statements();
            BallerinaExpression condition = getErrorHandlerRecCondition(ctx, errRec);
            ElseIfClause elseIfClause = new ElseIfClause(condition, elseIfBody);
            elseIfClauses.add(elseIfClause);
        }

        List<Statement> elseBody;
        ErrorHandlerRecord lastErrRec = errHandlerRecords.getLast();
        List<Statement> body = convertMuleRegularBlock(ctx, lastErrRec).statements();
        BallerinaExpression lastCondition = getErrorHandlerRecCondition(ctx, lastErrRec);
        if (lastCondition.expr().equals("true")) {
            elseBody = body;
        } else {
            elseIfClauses.add(new ElseIfClause(lastCondition, body));
            elseBody = failsUnmatched ? List.of(stmtFrom("fail %s;".formatted(Constants.ON_FAIL_ERROR_VAR_REF)))
                    : List.of();
        }

        IfElseStatement ifElseStmt = new IfElseStatement(ifCondition, ifBody, elseIfClauses, elseBody);

        List<Statement> statementList = new ArrayList<>();
        statementList.add(stmtFrom("\n// TODO: if conditions may require some manual adjustments\n"));
        statementList.add(ifElseStmt);
        return statementList;
    }

    /**
     * Whether the statements of {@link #convertErrorHandlerRecords} always fail, so nothing placed after them runs.
     *
     * @param errHandlerRecords the records of an error handler
     * @return true if every record ends in a raise-error
     */
    public static boolean alwaysFails(List<ErrorHandlerRecord> errHandlerRecords) {
        if (errHandlerRecords.isEmpty()) {
            return false;
        }
        // A single record is converted without its condition, and several records end in an else that fails
        return errHandlerRecords.stream().allMatch(errRec -> endsWithRaiseError(errRec.errorBlocks()));
    }

    private static BallerinaExpression getErrorHandlerRecCondition(Context ctx, ErrorHandlerRecord errRec) {
        StringBuilder conditionExpr = new StringBuilder();
        if (!errRec.type().isEmpty()) {
            errorTypeCondition(ctx, errRec.type()).ifPresent(conditionExpr::append);
        }
        if (!errRec.when().isEmpty()) {
            if (!conditionExpr.isEmpty()) {
                conditionExpr.append(" && ");
            }
            conditionExpr.append("%s.message() ==".formatted(Constants.ON_FAIL_ERROR_VAR_REF))
                    .append(parseAsBalString(errRec.when()));
        }

        return exprFrom(conditionExpr.isEmpty() ? "true" : conditionExpr.toString());
    }

    private static Optional<String> errorTypeCondition(Context ctx, String muleErrorTypes) {
        List<String> types = Stream.of(muleErrorTypes.split(","))
                .map(String::trim)
                .filter(type -> !type.isEmpty())
                .toList();
        if (types.contains("ANY") || types.contains("MULE:ANY")) {
            return Optional.empty();
        }
        Set<String> balTypes = new LinkedHashSet<>();
        Set<Integer> statusCodes = new LinkedHashSet<>();
        for (String type : types) {
            List<Integer> typeStatusCodes = HTTP_RESPONSE_ERROR_STATUS_CODES.getOrDefault(type, List.of());
            statusCodes.addAll(typeStatusCodes);
            // A raise-error of a type that covers several statuses still raises its own distinct type
            if (typeStatusCodes.size() == 1) {
                continue;
            }
            balTypes.add(ConversionUtils.declareErrorType(ctx, type));
            balTypes.addAll(APIKIT_REQUEST_ERRORS.getOrDefault(type, List.of()));
        }
        if (balTypes.stream().anyMatch(type -> type.startsWith("http:"))) {
            ctx.addImport(Constants.HTTP_MODULE_IMPORT);
        }
        List<String> conditions = new ArrayList<>();
        if (!balTypes.isEmpty()) {
            conditions.add("%s is %s".formatted(Constants.ON_FAIL_ERROR_VAR_REF, String.join("|", balTypes)));
        }
        if (!statusCodes.isEmpty()) {
            conditions.add("%1$s is %2$s && %1$s.detail().statusCode is %3$s".formatted(
                    Constants.ON_FAIL_ERROR_VAR_REF, declareHttpResponseErrorType(ctx),
                    String.join("|", statusCodes.stream().map(String::valueOf).toList())));
        }
        return Optional.of(conditions.size() == 1 ? conditions.getFirst()
                : "(%s)".formatted(String.join(" || ", conditions)));
    }

    private static String parseAsBalString(String input) {
        if (input == null) {
            return "null";
        }

        return "\"" + input
                .replace("\\", "\\\\")     // Escape backslashes first
                .replace("\"", "\\\"")     // Escape double quotes
                .replace("\n", "\\n")      // Escape newlines
                .replace("\r", "\\r")      // Escape carriage returns
                .replace("\t", "\\t")      // Escape tabs
                .replace("\b", "\\b")      // Escape backspace
                .replace("\f", "\\f")      // Escape form feed
                + "\"";
    }

    public static <T extends MuleRecord> WorkerStatementResult convertMuleRegularBlocks(Context ctx,
                                                                                        List<T> muleRecords) {
        List<Statement> statements = new ArrayList<>();
        List<NamedWorkerDecl> workers = new ArrayList<>();
        for (MuleRecord mr : muleRecords) {
            WorkerStatementResult workerStatementResult = convertMuleRegularBlock(ctx, mr);
            statements.addAll(workerStatementResult.statements());
            workers.addAll(workerStatementResult.workers());
        }
        return new WorkerStatementResult(statements, workers);
    }

    public static ConversionResult convertMuleBlock(Context ctx, MuleRecord muleRec) {
        switch (muleRec) {
            case ErrorHandler errorHandler -> {
                return convertErrorHandler(ctx, errorHandler);
            }
            default -> {
                return convertMuleRegularBlock(ctx, muleRec);
            }
        }
    }

    public static WorkerStatementResult convertMuleRegularBlock(Context ctx, MuleRecord muleRec) {
        switch (muleRec) {
            case Logger lg -> {
                return convertLogger(ctx, lg);
            }
            case SetVariable setVariable -> {
                return convertSetVariable(ctx, setVariable);
            }
            case RemoveVariable removeVariable -> {
                return convertRemoveVariable(ctx, removeVariable);
            }
            case Payload payload -> {
                return convertSetPayload(ctx, payload);
            }
            case Choice choice -> {
                return convertChoice(ctx, choice);
            }
            case FlowReference flowReference -> {
                return convertFlowReference(ctx, flowReference);
            }
            case ObjectToJson objectToJson -> {
                return convertObjectToJson(ctx, objectToJson);
            }
            case ObjectToString objectToString -> {
                return convertObjectToString(ctx, objectToString);
            }
            case OnErrorContinue onErrorContinue -> {
                return convertOnErrorContinue(ctx, onErrorContinue);
            }
            case OnErrorPropagate onErrorPropagate -> {
                return convertOnErrorPropagate(ctx, onErrorPropagate);
            }
            case RaiseError raiseError -> {
                return convertRaiseError(ctx, raiseError);
            }
            case ExpressionComponent ec -> {
                return convertExprComponent(ctx, ec);
            }
            case Enricher enricher -> {
                return convertEnricher(ctx, enricher);
            }
            case HttpRequest httpRequest -> {
                WorkerStatementResult result = convertHttpRequest(ctx, httpRequest);
                ctx.attributesOrigin = Context.AttributesOrigin.HTTP_REQUEST;
                return result;
            }
            case Database database -> {
                WorkerStatementResult result = convertDatabase(ctx, database);
                ctx.attributesOrigin = Context.AttributesOrigin.NONE;
                return result;
            }
            case Async async -> {
                return convertAsync(ctx, async);
            }
            case Try tr -> {
                return convertTry(ctx, tr);
            }
            case Foreach foreach -> {
                return convertForeach(ctx, foreach);
            }
            case ScatterGather scatterGather -> {
                return convertScatterGather(ctx, scatterGather);
            }
            case FirstSuccessful firstSuccessful -> {
                return convertFirstSuccessful(ctx, firstSuccessful);
            }
            case VMPublish vmPublish -> {
                return convertVMPublish(ctx, vmPublish);
            }
            case TransformMessage transformMessage -> {
                return convertTransformMessage(ctx, transformMessage);
            }
            case ApiKitRouter apiKitRouter -> {
                return new WorkerStatementResult(List.of());
            }
            case AnypointMqAck ack -> {
                return convertAnypointMqAck(ctx, ack);
            }
            case AnypointMqPublish publish -> {
                return convertAnypointMqPublish(ctx, publish);
            }
            case UnsupportedBlock unsupportedBlock -> {
                ctx.attributesOrigin = Context.AttributesOrigin.UNKNOWN;
                return convertUnsupportedBlock(ctx, unsupportedBlock);
            }
            case null -> throw new IllegalStateException();
            default -> throw new UnsupportedOperationException();
        }
    }

    private static WorkerStatementResult convertLogger(Context ctx, Logger lg) {
        String logFuncName = getBallerinaLogFunction(lg.level());
        Optional<String> dwScript = extractDataWeaveScript(lg.message());
        if (dwScript.isPresent()) {
            return convertDataWeaveLogger(ctx, logFuncName, dwScript.get());
        }
        List<Statement> stmts = new ArrayList<>();
        try {
            String stringLiteral = convertMuleExprToBalStringLiteral(ctx, lg.message());
            BallerinaStatement stmt = stmtFrom("log:%s(%s);".formatted(logFuncName, stringLiteral));
            stmts.add(stmt);
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
        }
        return new WorkerStatementResult(stmts);
    }

    @NotNull
    private static Optional<String> extractDataWeaveScript(String message) {
        if (message == null || !message.startsWith("#[") || !message.endsWith("]")) {
            return Optional.empty();
        }
        String script = message.substring(2, message.length() - 1).strip();
        return script.startsWith(Constants.DW_SCRIPT_HEADER_PREFIX) ? Optional.of(script) : Optional.empty();
    }

    private static WorkerStatementResult convertDataWeaveLogger(Context ctx, String logFuncName, String dwScript) {
        List<Statement> stmts = new ArrayList<>();
        String varName = Constants.VAR_LOG_MESSAGE_TEMPLATE
                .formatted(ctx.projectCtx.counters.logMessageVarCount++);
        try {
            DWReader.InlineDWScript inlineDWScript =
                    DWReader.processInlineDWScript(dwScript, ctx, stmts, varName, "_dwMethod");
            stmts.add(new BallerinaStatement(inlineDWScript.statement()));
            stmts.add(stmtFrom("log:%s(%s);".formatted(logFuncName,
                    logMessageSerializationExpr(varName, inlineDWScript.outputType()))));
        } catch (DWCodeGenException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert DataWeave script "
                    + e.getScriptIdentifier()));
        }
        return new WorkerStatementResult(stmts);
    }

    private static String logMessageSerializationExpr(String varName, String outputType) {
        // Mule logs untyped output (application/dw, application/java, application/csv, or no directive at all)
        // in its plain form, so a string must not be quoted the way `toJsonString` quotes it.
        return DWUtils.BAL_ANYDATA_TYPE_NAME.equals(outputType)
                ? varName + ".toString()"
                : varName + ".toJsonString()";
    }

    private static String getBallerinaLogFunction(LogLevel logLevel) {
        return switch (logLevel) {
            case DEBUG -> "printDebug";
            case ERROR -> "printError";
            case INFO, TRACE -> "printInfo";
            case WARN -> "printWarn";
        };
    }

    private static WorkerStatementResult convertAnypointMqAck(Context ctx, AnypointMqAck ack) {
        List<Statement> stmts = new ArrayList<>();
        if (ctx.jmsCaller == null) {
            stmts.add(new Statement.Comment("TODO: anypoint-mq:ack requires a JMS caller context"));
            return new WorkerStatementResult(stmts);
        }
        String messageExpr = Constants.ATTRIBUTES_FIELD_ACCESS + "." + Constants.JMS_MESSAGE_REF;
        Statement ackCall = new Statement.CallStatement(new BallerinaModel.Expression.Check(
                new BallerinaModel.Action.RemoteMethodCallAction(ctx.jmsCaller, "acknowledge",
                        List.of(new BallerinaModel.Expression.TypeCast(
                                common.ConversionUtils.typeFrom(JMS_MESSAGE_TYPE), exprFrom(messageExpr))))));
        stmts.add(ackCall);
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertAnypointMqPublish(Context ctx, AnypointMqPublish publish) {
        List<Statement> stmts = new ArrayList<>();

        // Add JMS import
        ctx.currentFileCtx.balConstructs.imports.add(new Import(Constants.ORG_BALLERINAX, Constants.MODULE_JMS));

        Context.JMSMessageProducerLookupKey key =
                new Context.JMSMessageProducerLookupKey(publish.configRef(), publish.destination());
        BallerinaModel.Expression.VariableReference producer = ctx.inServiceGen ?
                ctx.messageProducers.computeIfAbsent(key, k -> getJMSMessageProducer(ctx, ctx.initFunctionBody, k)) :
                getJMSMessageProducer(ctx, stmts, key);

        // Handle message properties (DataWeave/MEL script)
        publish.properties().ifPresent(msg -> {
            try {
                Statement.VarDeclStatment message = new Statement.VarDeclStatment(JMS_MAP_MESSAGE_TYPE,
                        "jmsMessage" + ctx.projectCtx.counters.jmsMessageCount++,
                        new BallerinaModel.Expression.MappingConstructor(
                                List.of(new BallerinaModel.Expression.MappingConstructor.MappingField("content",
                                        common.ConversionUtils.exprFrom(convertMELToBal(ctx, msg, false))))));
                stmts.add(message);
                stmts.add(new Statement.CallStatement(new BallerinaModel.Expression.Check(
                        new BallerinaModel.Action.RemoteMethodCallAction(producer, "send", List.of(message.ref())))));
            } catch (ScriptConversionException e) {
                stmts.add(new Statement.Comment("TODO: failed to convert properties script: " + e.getMessage()));
            }
        });
        return new WorkerStatementResult(stmts);
    }

    private static BallerinaModel.Expression.VariableReference getJMSMessageProducer(
            Context ctx,
            List<Statement> stmtBuffer,
            Context.JMSMessageProducerLookupKey key) {
        // Add configurable variable for JMS provider URL
        String jmsProviderUrlVar = "JMS_PROVIDER_URL";
        ConversionUtils.addConfigVarEntry(ctx, jmsProviderUrlVar, null);

        var mqConfigRef = key.connectionConfig();
        var destination = key.destination();
        // Get JMS connection config
        BallerinaModel.Expression.VariableReference jmsConnectionConfig =
                getJmsConnectionConfig(ctx,
                        new BallerinaModel.Expression.VariableReference(jmsProviderUrlVar), mqConfigRef);

        Statement.VarDeclStatment connection = new Statement.VarDeclStatment(JMS_CONNECTION_TYPE,
                "connection" + ctx.projectCtx.counters.jmsConnectionCount++,
                new BallerinaModel.Expression.Check(
                        new BallerinaModel.Expression.NewExpression(List.of(jmsConnectionConfig))));
        stmtBuffer.add(connection);

        Statement.VarDeclStatment session =
                new Statement.VarDeclStatment(JMS_SESSION_TYPE, "session" + ctx.projectCtx.counters.jmsSessionCount++,
                        new BallerinaModel.Expression.Check(
                                new BallerinaModel.Action.RemoteMethodCallAction(connection.ref(), "createSession",
                                        List.of())));
        stmtBuffer.add(session);

        String producerName = "producer" + ctx.projectCtx.counters.jmsProducerCount++;
        BallerinaModel.Expression.Check producerConstructExpr = new BallerinaModel.Expression.Check(
                new BallerinaModel.Expression.MethodCall(
                        session.ref(),
                        "createProducer",
                        List.of(new BallerinaModel.Expression.MappingConstructor(
                                List.of(
                                        new BallerinaModel.Expression.MappingConstructor.MappingField("'type",
                                                new BallerinaModel.Expression.VariableReference("jms:QUEUE")),
                                        new BallerinaModel.Expression.MappingConstructor.MappingField("name",
                                                new StringConstant(destination)))))));
        if (ctx.inServiceGen) {
            ctx.serviceFields.add(new BallerinaModel.ObjectField(JMS_MESSAGE_PRODUCER_TYPE, producerName));
            BallerinaModel.Expression.VariableReference serviceRef =
                    new BallerinaModel.Expression.VariableReference("self." + producerName);
            stmtBuffer.add(new Statement.VarAssignStatement(serviceRef, producerConstructExpr));
            return serviceRef;
        }
        Statement.VarDeclStatment producer =
                new Statement.VarDeclStatment(JMS_MESSAGE_PRODUCER_TYPE, producerName, producerConstructExpr);
        stmtBuffer.add(producer);
        return producer.ref();
    }

    private static WorkerStatementResult convertSetVariable(Context ctx, SetVariable setVariable) {
        String varName = ConversionUtils.convertToBalIdentifier(setVariable.variableName());
        List<Statement> stmts = new ArrayList<>();
        try {
            String balExpr = convertMuleExprToBal(ctx, setVariable.value());
            String type = inferTypeFromBalExpr(balExpr);

            ctx.projectCtx.declareVarWrite(varName, type);

            var stmt = stmtFrom(String.format("%s.%s = %s;", Constants.VARS_FIELD_ACCESS, varName, balExpr));
            stmts.add(stmt);
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
        }
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertRemoveVariable(Context ctx, RemoveVariable removeVariable) {
        String variableName = removeVariable.variableName();
        if (variableName.startsWith("#[vars.") && variableName.endsWith("]")) {
            variableName = variableName.substring(7, variableName.length() - 1);
        }

        String varName = ConversionUtils.convertToBalIdentifier(variableName);
        Statement stmt;
        if (removeVariable.kind() == Kind.REMOVE_VARIABLE && ctx.projectCtx.vars.containsKey(varName)) {
            stmt = stmtFrom(String.format("%s.%s = %s;", Constants.VARS_FIELD_ACCESS, varName, "()"));
        } else {
            // Removing undeclared variable in mule won't give error, so we just ignore it here
            return new WorkerStatementResult(Collections.emptyList());
        }
        return new WorkerStatementResult(List.of(stmt));
    }

    private static WorkerStatementResult convertSetPayload(Context ctx, Payload payload) {
        String pyld;
        String type;
        Optional<String> todo = Optional.empty();
        List<Statement> stmts = new ArrayList<>();
        try {
            boolean isJson = isJsonMimeType(payload.mimeType());
            boolean isPlainText = isPlainText(payload.expr());
            Optional<String> jsonLiteral = isJson && isPlainText ? toBalJsonLiteral(payload.expr())
                    : Optional.empty();
            if (jsonLiteral.isPresent()) {
                pyld = jsonLiteral.get();
                type = "json";
            } else if (isJson && (!isPlainText || isJsonText(payload.expr()))) {
                pyld = "%s(%s)".formatted(Constants.FUNC_TO_JSON_PAYLOAD, isPlainText
                        ? toBalStringLiteral(payload.expr()) : convertMuleExprToBal(ctx, payload.expr()));
                addToJsonPayloadFunction(ctx);
                type = "json";
            } else {
                if (isJson) {
                    todo = Optional.of("TODO: value is not valid JSON, so it is kept as a string although "
                            + "mimeType is " + payload.mimeType());
                }
                pyld = convertMuleExprToBal(ctx, payload.expr());
                type = inferTypeFromBalExpr(pyld);
            }
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
            return new WorkerStatementResult(stmts);
        }

        String payloadVar = String.format(Constants.VAR_PAYLOAD_TEMPLATE,
                ctx.projectCtx.counters.payloadVarCount++);
        stmts.add(stmtFrom("\n\n// set payload\n" + todo.map(comment -> "// " + comment + "\n").orElse("")));
        stmts.add(stmtFrom(String.format("%s %s = %s;", type, payloadVar, pyld)));
        stmts.add(stmtFrom(String.format("%s.payload = %s;", Constants.CONTEXT_REFERENCE,
                payloadVar)));
        return new WorkerStatementResult(stmts);
    }

    private static void addToJsonPayloadFunction(Context ctx) {
        if (ctx.projectCtx.functionExists(Constants.FUNC_TO_JSON_PAYLOAD)) {
            return;
        }
        ctx.currentFileCtx.balConstructs.commonFunctions.put(Constants.FUNC_TO_JSON_PAYLOAD,
                Function.publicFunction(Constants.FUNC_TO_JSON_PAYLOAD,
                        List.of(new Parameter(Constants.PAYLOAD_REF, Constants.BAL_ANYDATA_TYPE)), typeFrom("json"),
                        List.of(new Statement.Comment(
                                        "Like Mule, text that is not JSON, or is a JSON string, is kept as it is"),
                                stmtFrom("if payload is string { json|error parsed = payload.fromJsonString(); "
                                        + "return parsed is json && parsed !is string ? parsed : payload; }"),
                                stmtFrom("return payload.toJson();"))));
    }

    private static WorkerStatementResult convertChoice(Context ctx, Choice choice) {
        List<WhenInChoice> whens = choice.whens();
        assert !whens.isEmpty(); // For valid mule config, there is at least one when

        List<Statement> stmts = new ArrayList<>();
        WhenInChoice firstWhen = whens.getFirst();
        String ifCondition;
        try {
            ifCondition = convertMuleExprToBal(ctx, firstWhen.condition());
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
            ifCondition = "false";
        }
        List<Statement> ifBody = new ArrayList<>();
        for (MuleRecord mr : firstWhen.process()) {
            List<Statement> statements = convertMuleRegularBlock(ctx, mr).statements();
            ifBody.addAll(statements);
        }

        List<ElseIfClause> elseIfClauses = new ArrayList<>(whens.size() - 1);
        for (int i = 1; i < whens.size(); i++) {
            WhenInChoice when = whens.get(i);
            List<Statement> elseIfBody = new ArrayList<>();
            for (MuleRecord mr : when.process()) {
                List<Statement> statements = convertMuleRegularBlock(ctx, mr).statements();
                elseIfBody.addAll(statements);
            }
            String whenCondition;
            try {
                whenCondition = convertMuleExprToBal(ctx, when.condition());
            } catch (ScriptConversionException e) {
                stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
                whenCondition = "false";
            }
            ElseIfClause elseIfClause = new ElseIfClause(exprFrom(whenCondition), elseIfBody);
            elseIfClauses.add(elseIfClause);
        }

        List<Statement> elseBody = new ArrayList<>(choice.otherwiseProcess().size());
        for (MuleRecord mr : choice.otherwiseProcess()) {
            List<Statement> statements = convertMuleRegularBlock(ctx, mr).statements();
            elseBody.addAll(statements);
        }

        var ifElseStmt = new IfElseStatement(exprFrom(ifCondition), ifBody, elseIfClauses, elseBody);
        stmts.add(ifElseStmt);
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertFlowReference(Context ctx, FlowReference flowReference) {
        String flowName = flowReference.flowName();
        List<Statement> statements = new ArrayList<>();
        String funcRef = ctx.getFlowFuncRef(flowName).orElseGet(() -> {
            statements.add(new Statement.Comment("TODO: failed to find flow %s".formatted(flowName)));
            return flowName;
        });
        var stmt = stmtFrom(String.format("%s(%s);", funcRef, Constants.CONTEXT_REFERENCE));
        statements.add(stmt);
        return new WorkerStatementResult(statements);
    }

    private static WorkerStatementResult convertObjectToJson(Context ctx, ObjectToJson objectToJson) {
        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// json transformation\n"));
        // object to json transformer implicitly sets the payload
        stmts.add(stmtFrom("%s = %s.toJson();".formatted(Constants.PAYLOAD_FIELD_ACCESS,
                Constants.PAYLOAD_FIELD_ACCESS)));
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertObjectToString(Context ctx, ObjectToString objectToString) {
        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// string transformation\n"));
        // object to string transformer implicitly sets the payload
        stmts.add(stmtFrom("%s = %s.toString();".formatted(Constants.PAYLOAD_FIELD_ACCESS,
                Constants.PAYLOAD_FIELD_ACCESS)));
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertExprComponent(Context ctx, ExpressionComponent ec) {
        List<Statement> stmts = new ArrayList<>();
        try {
            String convertedExpr = convertMuleExprToBal(ctx, String.format("#[%s]", ec.exprCompContent()));
            ConversionUtils.processExprCompContent(ctx, convertedExpr);
            stmts.add(stmtFrom(convertedExpr));
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
        }
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertEnricher(Context ctx, Enricher enricher) {
        List<Statement> stmts = new ArrayList<>();
        // TODO: support no source
        String source;
        String target;
        try {
            source = convertMuleExprToBal(ctx, enricher.source());
            target = convertMuleExprToBal(ctx, enricher.target());
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
            return new WorkerStatementResult(stmts);
        }

        if (target.startsWith(Constants.VARS_FIELD_ACCESS + ".")) {
            String var = target.replace(Constants.VARS_FIELD_ACCESS + ".", "");
            ctx.projectCtx.declareVarWrite(var, "string");
        }

        if (enricher.innerBlock().isEmpty()) {
            stmts.add(stmtFrom(String.format("%s = %s;", target, source)));
        } else {
            WorkerStatementResult workerStatementResult = convertMuleRegularBlock(ctx, enricher.innerBlock().get());
            List<Statement> enricherStmts = new ArrayList<>(workerStatementResult.statements());

            String methodName = Constants.FUNC_NAME_ENRICHER_TEMPLATE
                    .formatted(ctx.projectCtx.counters.enricherFuncCount);
            Function func = new Function(Optional.of("public"), methodName, Constants.FUNC_PARAMS_WITH_CONTEXT,
                    Optional.of(typeFrom("string?")), new BlockFunctionBody(enricherStmts));
            ctx.currentFileCtx.balConstructs.functions.add(func);

            enricherStmts.add(stmtFrom("return %s;".formatted(source)));
            stmts.add(stmtFrom("%s = %s(%s.clone());".formatted(target,
                    Constants.FUNC_NAME_ENRICHER_TEMPLATE.formatted(ctx.projectCtx.counters.enricherFuncCount++),
                    Constants.CONTEXT_REFERENCE)));
        }
        return new WorkerStatementResult(stmts);
    }

    private static String extractVariables(Context cx, String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }

        // Pattern to match ${...} expressions, including those with :: and other
        // characters
        Pattern pattern = Pattern.compile("\\$\\{([^}]+)\\}");
        Matcher matcher = pattern.matcher(value);
        StringBuilder result = new StringBuilder();
        int lastEnd = 0;
        boolean concat = false;
        while (matcher.find()) {
            concat = true;
            // Add text before the match
            result.append(value, lastEnd, matcher.start());

            // Extract the variable name (content between ${ and })
            String variableName = matcher.group(1);

            // Process the variable name using ConversionUtils.processPropertyName
            String processedName = ConversionUtils.processPropertyName(cx, variableName);

            // Replace with processed variable name
            result.append("${").append(processedName).append("}");

            lastEnd = matcher.end();
        }

        // Add remaining text after the last match
        result.append(value.substring(lastEnd));
        String body = result.toString();
        return concat ? "string `%s`".formatted(body) : "\"%s\"".formatted(body);
    }

    private static WorkerStatementResult convertHttpRequest(Context ctx, HttpRequest httpRequest) {
        List<Statement> stmts = new ArrayList<>();
        boolean isConfigurablePath = httpRequest.path().startsWith("${");
        String path;
        if (isConfigurablePath) {
            path = extractVariables(ctx, httpRequest.path());
        } else {
            try {
                path = getBallerinaClientResourcePath(ctx, httpRequest.path(),
                        httpRequest.uriParamsScript().map(script -> REQUEST_URI_PARAMS_VAR));
            } catch (ScriptConversionException e) {
                stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
                return new WorkerStatementResult(stmts);
            }
        }
        String method = httpRequest.method();
        String url = extractVariables(ctx, httpRequest.url().get());
        Map<String, String> queryParams = httpRequest.queryParams();

        stmts.add(stmtFrom("\n\n// http client request\n"));
        String escapedConfigRef = ConversionUtils.convertToBalIdentifier(httpRequest.configRef());
        stmts.add(stmtFrom(String.format("http:Client %s = check new(%s%s);", escapedConfigRef, url,
                clientTimeoutArg(ctx, httpRequest, stmts))));

        String headersVar = httpRequest.headersScript()
                .map(script -> processMapScript(ctx, script, stmts, "headers"))
                .orElse(null);

        String uriParamsVar = httpRequest.uriParamsScript()
                .map(script -> processMapScript(ctx, script, stmts, REQUEST_URI_PARAMS_VAR))
                .orElse(null);

        String queryParamsVar = httpRequest.queryParamsScript()
                .map(script -> processMapScript(ctx, script, stmts, "queryParams"))
                .orElse(null);

        Optional<String> sentCorrelationId = sentCorrelationId(ctx, httpRequest, stmts);
        if (sentCorrelationId.isPresent() && headersVar != null) {
            // An X-Correlation-ID set in http:headers wins over the one Mule sends
            stmts.add(stmtFrom(("if %1$s.keys().every(key => !key.equalsIgnoreCaseAscii(\"%2$s\")) "
                    + "{ %1$s[\"%2$s\"] = %3$s; }").formatted(headersVar, Constants.CORRELATION_ID_HEADER,
                    sentCorrelationId.get())));
        }
        Optional<String> correlationIdArg = headersVar != null ? Optional.empty() : sentCorrelationId.map(
                id -> "headers = {\"%s\": %s}".formatted(Constants.CORRELATION_ID_HEADER, id));

        String clientResultVar = String.format(Constants.VAR_CLIENT_RESULT_TEMPLATE,
                ctx.projectCtx.counters.clientResultVarCount++);

        if (isConfigurablePath) {
            String pathRepr = buildPathRepresentation(httpRequest.uriParamsScript());
            String queryParamsStr = buildQueryParamsString(httpRequest.queryParamsScript());
            String commentMessage = String.format("Instead try to use %s->%s.%s.%s%s",
                    clientResultVar, escapedConfigRef, pathRepr, method.toLowerCase(), queryParamsStr);
            String pathBuilderFn = generateRequestPathBuilder(ctx, commentMessage);
            List<String> params = new ArrayList<>();
            params.add(path);
            params.add(uriParamsVar != null ? uriParamsVar : "{}");
            params.add(queryParamsVar != null ? queryParamsVar : "{}");
            String queryPathVarName = "queryPath";

            stmts.add(stmtFrom(
                    "string %s = check %s(%s);".formatted(queryPathVarName, pathBuilderFn, String.join(", ", params))));
            List<String> callArgs = new ArrayList<>();
            callArgs.add(queryPathVarName);
            if (headersVar != null) {
                callArgs.add(headersVar);
            }
            correlationIdArg.ifPresent(callArgs::add);
            stmts.add(stmtFrom("%s %s = check %s->%s(%s);".formatted(Constants.HTTP_RESPONSE_TYPE,
                    clientResultVar, escapedConfigRef, method.toLowerCase(), String.join(", ", callArgs))));
        } else {
            // Build HTTP request parameters
            List<String> params = new ArrayList<>();
            if (headersVar != null) {
                params.add(headersVar);
            }
            correlationIdArg.ifPresent(params::add);
            String queryParamsStr;
            try {
                queryParamsStr = genQueryParam(ctx, queryParams);
            } catch (ScriptConversionException e) {
                stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
                queryParamsStr = "";
            }
            if (!queryParamsStr.isEmpty()) {
                params.add(queryParamsStr);
            }
            if (queryParamsVar != null) {
                params.add("params = check %s.cloneWithType()".formatted(queryParamsVar));
            }

            stmts.add(stmtFrom("%s %s = check %s->%s.%s(%s);".formatted(Constants.HTTP_RESPONSE_TYPE,
                    clientResultVar, escapedConfigRef, path, method.toLowerCase(), String.join(", ", params))));
        }
        stmts.add(responseStatusCheck(ctx, httpRequest, clientResultVar));
        stmts.add(stmtFrom(String.format("%s.payload = check %s.getJsonPayload();",
                Constants.CONTEXT_REFERENCE, clientResultVar)));

        if (!httpRequest.unsupportedBlocks().isEmpty()) {
            stmts.add(stmtFrom(convertToUnsupportedTODO(ctx, httpRequest.unsupportedBlocks())));
        }

        return new WorkerStatementResult(stmts);
    }

    // Ballerina's client returns the response for any status, where Mule's http:request raises e.g. HTTP:NOT_FOUND
    @NotNull
    private static Statement responseStatusCheck(Context ctx, HttpRequest httpRequest, String responseVar) {
        Optional<String> successRanges = httpRequest.successStatusCodes()
                .flatMap(MuleConfigConverter::statusCodeRanges);
        if (successRanges.isEmpty()) {
            return new Statement.Comment(
                    "TODO: fail with %s when Mule's response validator%s rejects the status of %s".formatted(
                            Constants.HTTP_RESPONSE_ERROR_TYPE, httpRequest.successStatusCodes()
                                    .map(values -> " (successStatusCodes=\"%s\")".formatted(values)).orElse(""),
                            responseVar));
        }
        addCheckHttpResponseStatusFunction(ctx);
        return stmtFrom("check %s(%s%s);".formatted(Constants.FUNC_CHECK_HTTP_RESPONSE_STATUS, responseVar,
                successRanges.equals(statusCodeRanges(Constants.HTTP_DEFAULT_SUCCESS_STATUS_CODES))
                        ? "" : ", " + successRanges.get()));
    }

    @NotNull
    private static Optional<String> statusCodeRanges(String values) {
        List<String> ranges = new ArrayList<>();
        for (String value : values.split(",")) {
            String[] limits = value.split("\\.\\.", -1);
            if (limits.length > 2) {
                return Optional.empty();
            }
            try {
                int lower = Integer.parseInt(limits[0].trim());
                int upper = limits.length == 1 ? lower : Integer.parseInt(limits[1].trim());
                if (lower > upper) {
                    return Optional.empty();
                }
                ranges.add("[%d, %d]".formatted(lower, upper));
            } catch (NumberFormatException e) {
                // A property placeholder or an expression, which is only known at runtime
                return Optional.empty();
            }
        }
        return Optional.of("[%s]".formatted(String.join(", ", ranges)));
    }

    private static void addCheckHttpResponseStatusFunction(Context ctx) {
        if (ctx.projectCtx.functionExists(Constants.FUNC_CHECK_HTTP_RESPONSE_STATUS)) {
            return;
        }
        String errorType = declareHttpResponseErrorType(ctx);
        ctx.currentFileCtx.balConstructs.commonFunctions.put(Constants.FUNC_CHECK_HTTP_RESPONSE_STATUS,
                new Function(Constants.FUNC_CHECK_HTTP_RESPONSE_STATUS,
                        List.of(new Parameter("response", typeFrom(Constants.HTTP_RESPONSE_TYPE)),
                                new Parameter("successRanges", typeFrom("int[][]"), Optional.of(exprFrom(
                                        statusCodeRanges(Constants.HTTP_DEFAULT_SUCCESS_STATUS_CODES).get())))),
                        typeFrom(errorType + "?"),
                        List.of(stmtFrom("int statusCode = response.statusCode;"),
                                stmtFrom("""
                                        if successRanges.some(range => statusCode >= range[0] \
                                        && statusCode <= range[1]) {
                                            return;
                                        }"""),
                                stmtFrom("map<string[]> headers = {};"),
                                stmtFrom("""
                                        foreach string name in response.getHeaderNames() {
                                            string[]|http:HeaderNotFoundError values = response.getHeaders(name);
                                            if values is string[] {
                                                headers[name] = values;
                                            }
                                        }"""),
                                // Mule keeps the failed response, whose body a handler may read or pass on
                                stmtFrom("anydata body = ();"),
                                stmtFrom("string|http:ClientError text = response.getTextPayload();"),
                                stmtFrom("""
                                        if text is string {
                                            // Mule keeps a body that is not sent as JSON as a string
                                            json|error jsonBody = response.getContentType().includes("json") \
                                        ? text.fromJsonString() : text;
                                            body = jsonBody is json ? jsonBody : text;
                                        }"""),
                                stmtFrom(("return error %s(string `HTTP request failed: ${response.reasonPhrase} "
                                        + "(${statusCode})`, statusCode = statusCode, headers = headers, "
                                        + "body = body);").formatted(errorType)))));
    }

    @NotNull
    private static String declareHttpResponseErrorType(Context ctx) {
        if (!ctx.projectCtx.typeDefExists(Constants.HTTP_RESPONSE_ERROR_TYPE)) {
            ctx.currentFileCtx.balConstructs.typeDefs.put(Constants.HTTP_RESPONSE_ERROR_TYPE,
                    new ModuleTypeDef(Constants.HTTP_RESPONSE_ERROR_TYPE,
                            typeFrom("distinct error<record {| int statusCode; map<string[]> headers?; "
                                    + "anydata body?; |}>")));
        }
        return Constants.HTTP_RESPONSE_ERROR_TYPE;
    }

    // The request's sendCorrelationId wins over its config's. Mule sends the ID unless it is NEVER, so AUTO sends it.
    private static Optional<String> sentCorrelationId(Context ctx, HttpRequest httpRequest, List<Statement> stmts) {
        Optional<String> sendCorrelationId = httpRequest.sendCorrelationId()
                .or(() -> Optional.ofNullable(ctx.projectCtx.getHttpRequestConfig(httpRequest.configRef()))
                        .flatMap(HTTPRequestConfig::sendCorrelationId));
        if (sendCorrelationId.equals(Optional.of(Constants.SEND_CORRELATION_ID_NEVER))) {
            return Optional.empty();
        }
        if (httpRequest.correlationId().isEmpty()) {
            return Optional.of(Constants.CORRELATION_ID_FIELD_ACCESS);
        }
        try {
            return Optional.of(convertMuleExprToBalStringLiteral(ctx, httpRequest.correlationId().get()));
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert correlationId " + e.getMelExpression()));
            return Optional.empty();
        }
    }

    private static String clientTimeoutArg(Context ctx, HttpRequest httpRequest, List<Statement> stmts) {
        // Mule uses the first timeout set, in this order
        Optional<String> responseTimeout = httpRequest.responseTimeout()
                .or(() -> Optional.ofNullable(ctx.projectCtx.getHttpRequestConfig(httpRequest.configRef()))
                        .flatMap(HTTPRequestConfig::responseTimeout))
                .or(() -> ctx.projectCtx.defaultResponseTimeout);
        if (responseTimeout.isEmpty()) {
            return "";
        }
        if (!responseTimeout.get().matches("\\d+")) {
            stmts.add(new Statement.Comment("TODO: failed to convert responseTimeout " + responseTimeout.get()));
            return "";
        }
        return ", timeout = " + new BigDecimal(responseTimeout.get()).movePointLeft(3).stripTrailingZeros()
                .toPlainString();
    }

    private static String generateRequestPathBuilder(Context ctx, String todoComment) {
        ctx.addImport(new Import("ballerina", "lang.regexp"));
        ctx.addImport(new Import("ballerina", "url"));
        String pathParam = "path";
        String uriParam = "uriParams";
        String queryParam = "queryParams";
        List<Statement> body = List.of(common.ConversionUtils.stmtFrom("""
                \n// TODO: %s
                string requestPath = %s;
                foreach var [key, value] in %s.entries() {
                    requestPath = regexp:replaceAll(check regexp:fromString(string `\\{${key}\\}`), requestPath, value);
                }
                string[] queryParts = [];
                foreach var [key, value] in %s.entries() {
                    queryParts.push(string `${check url:encode(key, "UTF-8")}=${check url:encode(value, "UTF-8")}`);
                }
                if queryParts.length() > 0 {
                    requestPath += (requestPath.includes("?") ? "&" : "?") + string:'join("&", ...queryParts);
                }
                return requestPath;
                """.formatted(todoComment, pathParam, uriParam, queryParam)));
        String functionName = "pathBuilder" + ctx.projectCtx.counters.requestPathBuilderCount++;
        BallerinaModel.TypeDesc.MapTypeDesc stringMapTD = new BallerinaModel.TypeDesc.MapTypeDesc(
                BallerinaModel.TypeDesc.BuiltinType.STRING);
        ctx.addFunction(new Function(functionName,
                List.of(new Parameter(pathParam, BallerinaModel.TypeDesc.BuiltinType.STRING),
                        new Parameter(uriParam, stringMapTD),
                        new Parameter(queryParam, stringMapTD)),
                BallerinaModel.TypeDesc.UnionTypeDesc.of(BallerinaModel.TypeDesc.BuiltinType.STRING,
                        BallerinaModel.TypeDesc.BuiltinType.ERROR), body));
        return functionName;
    }

    private static String processMapScript(Context ctx, String script, List<Statement> stmts, String varName) {
        String nilableName = "%s_nilable".formatted(varName);
        try {
            stmts.add(stmtFrom(
                    "map<string?> %s = %s;".formatted(nilableName, convertMELToBal(ctx, script, true))));
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
        }
        stmts.add(stmtFrom(
                ("map<string> %1$s = map from string key in %2$s.keys() where %2$s.get(key) is string "
                        + "select [ key, <string>%2$s.get(key) ];").formatted(
                        varName, nilableName)));
        return varName;
    }

    /**
     * Converts the {@code http:body} element of an {@code http:response} or an {@code http:error-response} element. The
     * body overrides the payload produced by the flow, hence it is converted the same way as a {@code set-payload} and
     * has to be applied before the payload is written to the response.
     *
     * @param ctx        conversion context
     * @param bodyScript DataWeave script of the {@code http:body} element
     * @return statements assigning the body to the context payload
     */
    @NotNull
    public static List<Statement> convertHttpResponseBody(Context ctx, String bodyScript) {
        return convertSetPayload(ctx, new Payload(bodyScript, "")).statements();
    }

    /**
     * Converts the {@code http:headers} element of an {@code http:response} or an {@code http:error-response} element.
     * The headers are written to the response after its payload, so that a {@code Content-Type} declared here wins
     * over the one derived from the payload.
     *
     * @param ctx            conversion context
     * @param headersScript  DataWeave script of the {@code http:headers} element, empty when not declared
     * @param responseVarRef reference to the {@code http:Response} value the response is built on
     * @return statements setting the headers of the response
     */
    @NotNull
    public static List<Statement> convertHttpResponseHeaders(Context ctx, Optional<String> headersScript,
                                                            String responseVarRef) {
        if (headersScript.isEmpty()) {
            return Collections.emptyList();
        }
        HttpResponseHeaders headers = convertHttpResponseHeaderMap(ctx, headersScript.get());
        List<Statement> stmts = new ArrayList<>(headers.statements());
        headers.mapVar().ifPresent(mapVar -> stmts.add(setHttpResponseHeaders(mapVar, responseVarRef)));
        return stmts;
    }

    /**
     * Converts the {@code http:headers} element of an {@code http:response} element to a {@code map<string>}, for a
     * response that is not built on an {@code http:Response} value.
     *
     * @param ctx           conversion context
     * @param headersScript DataWeave script of the {@code http:headers} element
     * @return statements declaring the map, and the map's variable unless the script could not be converted
     */
    @NotNull
    public static HttpResponseHeaders convertHttpResponseHeaderMap(Context ctx, String headersScript) {
        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// http response headers\n"));
        try {
            String balExpr = convertMuleExprToBal(ctx, headersScript);
            declareReferencedVars(ctx, balExpr);
            stmts.add(stmtFrom("anydata %s = %s;".formatted(RESPONSE_HEADER_VALUES_VAR, balExpr)));
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
            return new HttpResponseHeaders(stmts, Optional.empty());
        }
        stmts.add(stmtFrom("map<string> %s = check %s.cloneWithType();".formatted(RESPONSE_HEADERS_VAR,
                RESPONSE_HEADER_VALUES_VAR)));
        return new HttpResponseHeaders(stmts, Optional.of(RESPONSE_HEADERS_VAR));
    }

    /**
     * @param statements statements declaring the headers
     * @param mapVar     variable of the string map holding the headers, empty when it was not declared
     */
    public record HttpResponseHeaders(List<Statement> statements, Optional<String> mapVar) {
    }

    /**
     * @param headersVar     variable of a {@code map<string>} holding response headers
     * @param responseVarRef reference to the {@code http:Response} value the response is built on
     * @return statement setting the headers on the response
     */
    @NotNull
    public static Statement setHttpResponseHeaders(String headersVar, String responseVarRef) {
        return new ForeachStatement(
                new TypeBindingPattern(typeFrom("[string, string]"), "[%s, %s]".formatted(HEADER_NAME_VAR,
                        HEADER_VALUE_VAR)),
                exprFrom("%s.entries()".formatted(headersVar)),
                List.of(stmtFrom("%s.setHeader(%s, %s);".formatted(responseVarRef, HEADER_NAME_VAR,
                        HEADER_VALUE_VAR))));
    }

    /**
     * Converts the {@code statusCode} attribute of an {@code http:response} or an {@code http:error-response} element.
     *
     * @param ctx            conversion context
     * @param statusCode     value of the {@code statusCode} attribute, empty when not declared
     * @param responseVarRef reference to the {@code http:Response} value the response is built on
     * @return statements setting the status code of the response
     */
    @NotNull
    public static List<Statement> convertHttpResponseStatusCode(Context ctx, Optional<String> statusCode,
                                                                String responseVarRef) {
        if (statusCode.isEmpty()) {
            return Collections.emptyList();
        }

        String balExpr;
        try {
            balExpr = convertHttpResponseStatusCodeExpr(ctx, statusCode.get());
        } catch (ScriptConversionException e) {
            return List.of(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
        }
        return List.of(stmtFrom("\n\n// http response status code\n%s.statusCode = %s;".formatted(responseVarRef,
                balExpr)));
    }

    /**
     * Converts the {@code statusCode} attribute of an {@code http:response} element to an {@code int} expression.
     *
     * @param ctx        conversion context
     * @param statusCode value of the {@code statusCode} attribute
     * @return the {@code int} expression
     * @throws ScriptConversionException when the value cannot be converted
     */
    @NotNull
    public static String convertHttpResponseStatusCodeExpr(Context ctx, String statusCode)
            throws ScriptConversionException {
        String balExpr = ConversionUtils.getAttrValInt(ctx, statusCode);
        declareReferencedVars(ctx, balExpr);
        if (!"int".equals(inferTypeFromBalExpr(balExpr)) && !balExpr.startsWith("check int:")) {
            balExpr = "check int:fromString((%s).toString())".formatted(balExpr);
        }
        return balExpr;
    }

    /**
     * Declares the variables the given expression reads but no {@code set-variable} has written, so that the generated
     * {@code Vars} record has a field for them. Mule variables set by a connector, such as the APIkit router status
     * code and outbound headers variables, are only read within {@code http:response} elements.
     */
    private static void declareReferencedVars(Context ctx, String balExpr) {
        Matcher matcher = VARS_REFERENCE_PATTERN.matcher(balExpr);
        while (matcher.find()) {
            ctx.projectCtx.declareVarRead(matcher.group(1));
        }
    }

    /**
     * Builds a path representation from URI params script. Extracts keys from the
     * DataWeave script and formats them as
     * Ballerina path segments.
     *
     * @param uriParamsScript Optional DataWeave script for URI params
     * @return Path representation like "/[id]" or "/[id]/[name]" or "/" if no URI
     *         params
     */
    private static String buildPathRepresentation(Optional<String> uriParamsScript) {
        final String basePath = "/basePath/";
        if (uriParamsScript.isEmpty()) {
            return basePath;
        }
        List<String> keys = extractMapKeys(uriParamsScript.get());
        if (keys.isEmpty()) {
            return basePath;
        }
        return basePath + String.join("/", keys.stream().map(key -> "[" + key + "]").toList());
    }

    /**
     * Builds a query params string representation from query params script.
     * Extracts keys from the DataWeave script and
     * formats them as function parameters.
     *
     * @param queryParamsScript Optional DataWeave script for query params
     * @return Query params string like "(language=language)" or "(key1=key1,
     *         key2=key2)" or empty string
     */
    private static String buildQueryParamsString(Optional<String> queryParamsScript) {
        if (queryParamsScript.isEmpty()) {
            return "";
        }
        List<String> keys = extractMapKeys(queryParamsScript.get());
        if (keys.isEmpty()) {
            return "";
        }
        return "(" + String.join(", ", keys.stream().map(key -> key + "=" + key).toList()) + ")";
    }

    /**
     * Extracts map keys from a DataWeave script by finding "key" : patterns.
     *
     * @param script DataWeave script containing a map literal
     * @return List of extracted keys
     */
    private static List<String> extractMapKeys(String script) {
        List<String> keys = new ArrayList<>();
        // Pattern to match "key" : in map literals
        Pattern pattern = Pattern.compile("\"([^\"]+)\"\\s*:");
        Matcher matcher = pattern.matcher(script);
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        return keys;
    }

    private static WorkerStatementResult convertDatabase(Context ctx, Database database) {
        ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_SQL, Optional.empty()));
        String streamConstraintType = Constants.GENERIC_RECORD_TYPE_REF;

        if (!ctx.projectCtx.typeDefExists(streamConstraintType)) {
            ctx.currentFileCtx.balConstructs.typeDefs.put(streamConstraintType,
                    new ModuleTypeDef(streamConstraintType, typeFrom(Constants.GENERIC_RECORD_TYPE)));
        }

        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// database operation\n"));
        String dbQueryVarName = Constants.VAR_DB_QUERY_TEMPLATE.formatted(ctx.projectCtx.counters.dbQueryVarCount++);
        stmts.add(stmtFrom("%s %s = %s;".formatted(Constants.SQL_PARAMETERIZED_QUERY_TYPE, dbQueryVarName,
                "`%s`".formatted(database.query()))));

        String dbStreamVarName = Constants.VAR_DB_STREAM_TEMPLATE.formatted(ctx.projectCtx.counters.dbStreamVarCount++);
        String escapedDbConfigRef = ConversionUtils.convertToBalIdentifier(database.configRef());
        stmts.add(stmtFrom("%s %s= %s->query(%s);"
                .formatted(Constants.DB_QUERY_DEFAULT_TEMPLATE.formatted(streamConstraintType),
                        dbStreamVarName, escapedDbConfigRef, dbQueryVarName)));

        if (!database.unsupportedBlocks().isEmpty()) {
            stmts.add(stmtFrom(convertToUnsupportedTODO(ctx, database.unsupportedBlocks())));
        }

        if (database.kind() == Kind.DB_SELECT) {
            String dbSelectVarName = Constants.VAR_DB_SELECT_TEMPLATE
                    .formatted(ctx.projectCtx.counters.dbSelectVarCount++);
            stmts.add(stmtFrom(String.format("%s[] %s = check from %s %s in %s select %s;", streamConstraintType,
                    dbSelectVarName, streamConstraintType, Constants.VAR_ITERATOR, dbStreamVarName,
                    Constants.VAR_ITERATOR)));
            // db:select implicitly sets the payload
            stmts.add(stmtFrom("%s.payload = %s;".formatted(Constants.CONTEXT_REFERENCE, dbSelectVarName)));
        }
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertAsync(Context ctx, Async async) {
        List<Statement> body = convertTopLevelMuleBlocks(ctx, async.flowBlocks());
        int asyncFuncId = ctx.projectCtx.counters.asyncFuncCount++;
        String funcName = String.format(FUNC_NAME_ASYC_TEMPLATE, asyncFuncId);
        Function function = Function.publicFunction(funcName, Constants.FUNC_PARAMS_WITH_CONTEXT, body);
        ctx.currentFileCtx.balConstructs.functions.add(function);

        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// async operation\n"));
        stmts.add(stmtFrom(String.format("_ = start %s(%s);", funcName, Constants.CONTEXT_REFERENCE)));
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertTry(Context ctx, Try tr) {
        List<Statement> stmts = convertTopLevelMuleBlocks(ctx, tr.flowBlocks());
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertForeach(Context ctx, Foreach foreach) {
        List<Statement> stmts = new ArrayList<>();
        String collection;
        try {
            collection = convertMuleExprToBal(ctx, foreach.collection());
        } catch (ScriptConversionException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert " + e.getMelExpression()));
            return new WorkerStatementResult(stmts);
        }

        // Generate unique variable names for the foreach loop
        String iteratorVar = String.format(Constants.VAR_ITERATOR_TEMPLATE,
                ctx.projectCtx.counters.foreachIteratorCount++);
        String originalPayloadVar = String.format(Constants.VAR_ORIGINAL_PAYLOAD_TEMPLATE,
                ctx.projectCtx.counters.originalPayloadVarCount++);

        stmts.add(stmtFrom("\n\n// foreach loop\n"));

        // Store original payload
        stmts.add(stmtFrom(
                String.format("anydata %s = %s.payload;", originalPayloadVar, Constants.CONTEXT_REFERENCE)));

        List<Statement> foreachBody = new ArrayList<>();
        foreachBody.add(stmtFrom(String.format("%s.payload = %s;", Constants.CONTEXT_REFERENCE, iteratorVar)));
        foreachBody.addAll(convertTopLevelMuleBlocks(ctx, foreach.flowBlocks()));

        ForeachStatement foreachStmt = new ForeachStatement(
                new TypeBindingPattern(typeFrom("anydata"), iteratorVar),
                exprFrom(collection),
                foreachBody);
        stmts.add(foreachStmt);

        // Restore original payload after foreach
        stmts.add(stmtFrom(String.format("%s.payload = %s;", Constants.CONTEXT_REFERENCE, originalPayloadVar)));
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertScatterGather(Context ctx, ScatterGather scatterGather) {
        List<Route> routes = scatterGather.routes();
        if (routes.isEmpty()) {
            return new WorkerStatementResult(List.of());
        }

        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// scatter-gather parallel execution\n"));

        // Create named workers for each route
        List<NamedWorkerDecl> workers = new ArrayList<>();
        String[] workerNames = new String[scatterGather.routes().size()];
        for (int i = 0; i < scatterGather.routes().size(); i++) {
            Route route = scatterGather.routes().get(i);
            String workerName = Constants.WORKER_SCATTER_GATHER
                    .formatted(ctx.projectCtx.counters.scatterGatherWorkerCount++);
            workerNames[i] = workerName;

            List<Statement> workerBody = new ArrayList<>();
            workerBody.add(stmtFrom(String.format("\n// Route %d\n", i)));

            // Convert route blocks to worker statements
            List<Statement> routeStmts = convertMuleRegularBlocks(ctx, route.flowBlocks()).statements();
            workerBody.addAll(routeStmts);

            // Send result back to main worker
            workerBody.add(stmtFrom(String.format("return %s.payload;", Constants.CONTEXT_REFERENCE)));

            NamedWorkerDecl workerDecl = new NamedWorkerDecl(workerName, Optional.of(typeFrom("anydata|error")),
                    workerBody);
            workers.add(workerDecl);
        }

        ForkStatement fork = new ForkStatement(workers);
        stmts.add(fork);

        // Collect results from all workers
        stmts.add(stmtFrom("\n\n// wait for all workers to complete\n"));
        String workerResultsVar =
                Constants.VAR_WORKER_RESULT_TEMPLATE.formatted(ctx.projectCtx.counters.workerWaitVarCount++);
        String scatterGatherResultsVar =
                Constants.VAR_SCATTER_GATHER_TEMPLATE.formatted(ctx.projectCtx.counters.scatterGatherVarCount++);
        stmts.add(stmtFrom(String.format("map<anydata|error> %s = wait {%s};",
                workerResultsVar, String.join(",", workerNames))));
        stmts.add(stmtFrom(String.format("map<anydata> %s = %s.entries().'map(e => %s(e[0], e[1])).'map(m => check m);",
                scatterGatherResultsVar, workerResultsVar, Constants.FUNC_WRAP_ROUTE_ERR)));

        if (!ctx.projectCtx.functionExists(Constants.FUNC_WRAP_ROUTE_ERR)) {
            List<Parameter> params = new ArrayList<>();
            params.add(new Parameter("key", typeFrom("string")));
            params.add(new Parameter("value", typeFrom("anydata|error")));

            List<Statement> body = new ArrayList<>();
            body.add(stmtFrom(
                    "if value is error { return error(string `Error in Route ${key}: ${value.message()}`, value); }"
            ));
            body.add(stmtFrom("return value;"));

            var errorWrapFunc = Function.publicFunction(Constants.FUNC_WRAP_ROUTE_ERR, params,
                    typeFrom("anydata|error"), body);
            ctx.currentFileCtx.balConstructs.commonFunctions.put(Constants.FUNC_WRAP_ROUTE_ERR, errorWrapFunc);
        }

        // Set the collected results as payload
        stmts.add(stmtFrom(String.format("%s.payload = %s;\n\n", Constants.CONTEXT_REFERENCE,
                scatterGatherResultsVar)));
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertFirstSuccessful(Context ctx, FirstSuccessful firstSuccessful) {
        List<Route> routes = firstSuccessful.routes();
        if (routes.isEmpty()) {
            return new WorkerStatementResult(List.of());
        }

        // Create a function for each route
        String[] funcNames = new String[firstSuccessful.routes().size()];
        for (int i = 0; i < firstSuccessful.routes().size(); i++) {
            Route route = firstSuccessful.routes().get(i);
            String funcName = Constants.FUNC_FIRST_SUCCESSFUL_ROUTE
                    .formatted(ctx.projectCtx.counters.firstSuccessfulFuncCount++);
            funcNames[i] = funcName;

            List<Statement> funcBody = new ArrayList<>();
            funcBody.add(stmtFrom("\n// Route %d\n".formatted(i)));

            // Convert route blocks to worker statements
            List<Statement> routeStmts = convertMuleRegularBlocks(ctx, route.flowBlocks()).statements();
            funcBody.addAll(routeStmts);

            funcBody.add(stmtFrom("return %s.payload;".formatted(Constants.CONTEXT_REFERENCE)));

            Function func = Function.publicFunction(funcName, Constants.FUNC_PARAMS_WITH_CONTEXT,
                    typeFrom("anydata|error"), funcBody);
            ctx.currentFileCtx.balConstructs.functions.add(func);
        }

        // Create a function that calls each function sequentially until one succeeds
        List<Statement> firstSuccessfulBody = new ArrayList<>();
        for (int i = 0; i < funcNames.length; i++) {
            String funcName = funcNames[i];
            firstSuccessfulBody.add(stmtFrom("anydata|error r%s = %s(%s);".formatted(i, funcName,
                    Constants.CONTEXT_REFERENCE)));
            firstSuccessfulBody.add(stmtFrom("if r%s !is error { return r%s; }".formatted(i, i)));
        }

        // If all routes fail, return an error with last error message
        firstSuccessfulBody.add(stmtFrom("return error(\"All routes failed\", r%s);".formatted(funcNames.length - 1)));

        int firstSuccessfulCount = ctx.projectCtx.counters.firstSuccessfulCount;
        ctx.projectCtx.counters.firstSuccessfulCount++;

        String firstSuccessfulFuncName = Constants.FUNC_FIRST_SUCCESSFUL.formatted(firstSuccessfulCount);
        Function firstSuccessfulFunc = Function.publicFunction(
                firstSuccessfulFuncName, Constants.FUNC_PARAMS_WITH_CONTEXT,
                typeFrom("anydata|error"), firstSuccessfulBody);
        ctx.currentFileCtx.balConstructs.functions.add(firstSuccessfulFunc);

        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n\n// first-successful sequential route execution\n"));
        String firstSuccessfulResultVar = Constants.VAR_FIRST_SUCCESSFUL_RESULT.formatted(firstSuccessfulCount);
        stmts.add(stmtFrom("anydata %s = check %s(%s);".formatted(firstSuccessfulResultVar, firstSuccessfulFuncName,
                Constants.CONTEXT_REFERENCE)));
        stmts.add(stmtFrom("%s.payload = %s;\n\n".formatted(Constants.CONTEXT_REFERENCE, firstSuccessfulResultVar)));
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertVMPublish(Context ctx, VMPublish vmPublish) {
        String queueName = vmPublish.queueName();
        String funcName = ctx.projectCtx.vmQueueNameToBalFuncMap.get(queueName);
        if (funcName == null) {
            funcName = String.format(Constants.FUNC_NAME_VM_RECEIVE_TEMPLATE,
                    ctx.projectCtx.counters.vmReceiveFuncCount++);
            ctx.projectCtx.vmQueueNameToBalFuncMap.put(queueName, funcName);
        }

        List<Statement> namedWorkerBody = new ArrayList<>(4);
        namedWorkerBody.add(stmtFrom("\n// VM Listener\n"));
        namedWorkerBody.add(stmtFrom("anydata receivedPayload = <- function;"));
        namedWorkerBody.add(stmtFrom("ctx.payload = receivedPayload;"));
        namedWorkerBody.add(stmtFrom(String.format("%s(ctx);", funcName)));

        List<Statement> stmts = new ArrayList<>(2);
        stmts.add(stmtFrom("\n\n// VM Publish\n"));
        stmts.add(stmtFrom(String.format("%s.payload -> W;", Constants.CONTEXT_REFERENCE)));

        NamedWorkerDecl worker = new NamedWorkerDecl("W", Optional.of(typeFrom("error?")), namedWorkerBody);
        return new WorkerStatementResult(stmts, List.of(worker));
    }

    private static WorkerStatementResult convertTransformMessage(Context ctx, TransformMessage transformMsg) {
        List<Statement> stmts = new ArrayList<>();
        String namePrefix = transformMsg.name()
                .map(ConversionUtils::convertToCamelCase)
                .orElse("_dwMethod");
        try {
            DWReader.processDWElements(transformMsg.children(), ctx, stmts, namePrefix);
        } catch (DWCodeGenException e) {
            stmts.add(new Statement.Comment("TODO: failed to convert DataWeave script "
                    + e.getScriptIdentifier()));
        }
        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertUnsupportedBlock(Context ctx, UnsupportedBlock unsupportedBlock) {
        String comment = ConversionUtils.convertToUnsupportedTODO(ctx, unsupportedBlock);
        // TODO: comment is not a statement. Find a better way to handle this
        // This works for now because we concatenate and create a body block `{ stmts }`
        // before parsing.
        return new WorkerStatementResult(List.of(stmtFrom(comment)));
    }

    // Mule 4.x Error Handling Converters
    private static ConversionResult convertErrorHandler(Context ctx, ErrorHandler errorHandler) {
        List<Statement> onFailBody;
        if (errorHandler.ref().isEmpty()) {
            onFailBody = convertErrorHandlerRecords(ctx, errorHandler.errorHandlers(), true);
        } else {
            // A reference function is provided. We create a function call statement
            String refName = errorHandler.ref();
            String funcRef = ConversionUtils.convertToBalIdentifier(refName);
            BallerinaStatement funcCallStmt = stmtFrom(String.format("%s(%s, %s);", funcRef,
                    Constants.CONTEXT_REFERENCE, Constants.ON_FAIL_ERROR_VAR_REF));
            onFailBody = Collections.singletonList(funcCallStmt);
        }

        TypeBindingPattern typeBindingPattern = new TypeBindingPattern(BAL_ERROR_TYPE, Constants.ON_FAIL_ERROR_VAR_REF);
        OnFailClause onFailClause = new OnFailClause(onFailBody, typeBindingPattern);
        return new FailClauseResult(onFailClause);
    }

    private static WorkerStatementResult convertOnErrorContinue(Context ctx, OnErrorContinue onErrorContinue) {
        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n// on-error-continue\n"));

        if (onErrorContinue.logException().equals("true")) {
            stmts.add(stmtFrom("log:printError(\"Message: \" + %s.message());"
                    .formatted(Constants.ON_FAIL_ERROR_VAR_REF)));
            stmts.add(stmtFrom("log:printError(\"Trace: \" + %s.stackTrace().toString());"
                    .formatted(Constants.ON_FAIL_ERROR_VAR_REF)));
            stmts.add(stmtFrom("\n\n"));
        }

        List<Statement> errorBlocks = convertMuleRegularBlocks(ctx, onErrorContinue.errorBlocks()).statements();
        stmts.addAll(errorBlocks);

        return new WorkerStatementResult(stmts);
    }

    private static WorkerStatementResult convertOnErrorPropagate(Context ctx, OnErrorPropagate onErrorPropagate) {
        List<Statement> stmts = new ArrayList<>();
        stmts.add(stmtFrom("\n// on-error-propagate\n"));

        if (onErrorPropagate.logException().equals("true")) {
            ctx.addImport(new Import(Constants.ORG_BALLERINA, Constants.MODULE_LOG));
            stmts.add(stmtFrom("log:printError(\"Message: \" + %s.message());"
                    .formatted(Constants.ON_FAIL_ERROR_VAR_REF)));
            stmts.add(stmtFrom("log:printError(\"Trace: \" + %s.stackTrace().toString());"
                    .formatted(Constants.ON_FAIL_ERROR_VAR_REF)));
            stmts.add(stmtFrom("\n\n"));
        }

        List<Statement> errorBlocks = convertMuleRegularBlocks(ctx, onErrorPropagate.errorBlocks()).statements();
        stmts.addAll(errorBlocks);

        // A trailing raise-error already fails, and the failure reaches the listener as a 500 response
        if (endsWithRaiseError(onErrorPropagate.errorBlocks())) {
            return new WorkerStatementResult(stmts);
        }
        if (ctx.projectCtx.attributes.containsKey(Constants.HTTP_RESPONSE_REF)) {
            stmts.add(stmtFrom("%s response = <%s>%s.%s;".formatted(Constants.HTTP_RESPONSE_TYPE,
                    Constants.HTTP_RESPONSE_TYPE,
                    Constants.ATTRIBUTES_FIELD_ACCESS,
                    Constants.HTTP_RESPONSE_REF)));
            stmts.add(stmtFrom("response.statusCode = 500;"));
        } else {
            // Add a panic statement to propagate the error
            stmts.add(stmtFrom("panic " + Constants.ON_FAIL_ERROR_VAR_REF + ";"));
        }

        return new WorkerStatementResult(stmts);
    }

    private static boolean endsWithRaiseError(List<MuleRecord> blocks) {
        return !blocks.isEmpty() && blocks.getLast() instanceof RaiseError;
    }

    private static WorkerStatementResult convertRaiseError(Context ctx, RaiseError raiseError) {
        List<Integer> statusCodes = HTTP_RESPONSE_ERROR_STATUS_CODES.getOrDefault(raiseError.type().trim(), List.of());
        if (statusCodes.size() == 1) {
            return new WorkerStatementResult(List.of(stmtFrom("fail error %s(\"%s\", statusCode = %d);".formatted(
                    declareHttpResponseErrorType(ctx), raiseError.description(), statusCodes.getFirst()))));
        }
        String errorType = ConversionUtils.declareErrorType(ctx, raiseError.type());
        BallerinaStatement stmt = stmtFrom("fail error %s(\"%s\");".formatted(errorType, raiseError.description()));
        return new WorkerStatementResult(List.of(stmt));
    }
}
