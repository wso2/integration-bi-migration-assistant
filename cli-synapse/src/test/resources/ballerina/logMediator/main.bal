import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /logmediator on httpListener {
    resource function get custom(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.variables.user = "alice";
            log:printDebug(string `event = login | user = ${convertToString(ctx.variables.user)}`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get categories(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            log:printInfo(string `event = info-event`);
            log:printDebug(string `event = trace-event`);
            log:printDebug(string `event = debug-event`);
            log:printWarn(string `event = warn-event`);
            log:printError(string `event = error-event`);
            log:printError(string `event = fatal-event`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get full(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(request)};
        do {
            ctx.payload = {"ping": "pong"};
            log:printInfo(string `To: ${messageInfo(ctx).to}, MessageID: urn:uuid:${messageInfo(ctx).id}, correlation_id: ${messageInfo(ctx).correlationId}, Direction: request, event = full-log, ${fullLogPayload(ctx.payload)}`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get invalid(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(request)};
        do {
            // TODO: Unrecognized log level 'verbose'; falling back to 'simple'.
            // Original Synapse:
            // <log level="verbose">

            // TODO: Unrecognized log category 'SEVERE'; falling back to 'INFO'.
            // Original Synapse:
            // <log category="SEVERE">
            log:printInfo(string `To: ${messageInfo(ctx).to}, MessageID: urn:uuid:${messageInfo(ctx).id}, correlation_id: ${messageInfo(ctx).correlationId}, Direction: request, event = bad-attrs`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get emptySeparator(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            log:printInfo(string `a = 1b = 2`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get unrecognizedChild(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            // TODO: A <log> child other than <property> or <message> is not supported; manual conversion required.
            // Original Synapse:
            // <foo xmlns="http://ws.apache.org/ns/synapse">not a real log child</foo>
            log:printInfo(string `event = weird`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get headers(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(request)};
        do {
            log:printInfo(string `correlation_id : ${messageInfo(ctx).correlationId}, event = headers-log`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get omElement(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            log:printInfo(string `body = ${convertToString(xml `<foo xmlns="http://ws.apache.org/ns/synapse">bar</foo>`)}`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get escaping(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            log:printInfo(string `quoted = say "hi" \n ${"$"}{x} ${"$"} ${"`"} padded =   spaced   ${"$"} ${"`"} xml = ${convertToString(xml `<code xmlns="http://ws.apache.org/ns/synapse">a${"`"}b ${"$"}{y}</code>`)}`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get expressions(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.payload = {"getQuote": {"request": {"symbol": "WSO2"}}};
            // TODO: unsupported function call in expression: 'fn:concat('Stock price - ',get-property('stock_price'))'

            // TODO: unsupported json-eval(...) path in expression (only $ and dotted field paths such as $.a.b are converted): 'json-eval($.items[0].name)'

            // TODO: unsupported get-property(...) call in expression: 'get-property('notSet')'
            log:printInfo(string `symbol = ${convertToString(check ctx.payload.toJson().getQuote.request.symbol)}, whole = ${convertToString(ctx.payload)}`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get viaSequence(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(request)};
        do {
            check LogSequence(ctx);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post fullPost(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(request)};
        do {
            check emitPayload(ctx, request);
            log:printInfo(string `To: ${messageInfo(ctx).to} | MessageID: urn:uuid:${messageInfo(ctx).id} | correlation_id: ${messageInfo(ctx).correlationId} | Direction: request | event = full-log | ${fullLogPayload(ctx.payload)}`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get template(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(request)};
        do {
            // TODO: MI 4.4's <message> template is not supported and is omitted from the logged message. Manual conversion required.
            // Original Synapse:
            // <message xmlns="http://ws.apache.org/ns/synapse">Order ${payload.id}</message>

            // TODO: MI 4.4's log attribute logMessageID="true" is not supported and is ignored. Manual conversion required.
            // Original Synapse:
            // <log logMessageID="true">

            // TODO: MI 4.4's log attribute logFullPayload="true" is not supported and is ignored. Manual conversion required.
            // Original Synapse:
            // <log logFullPayload="true">

            // TODO: unsupported function call in expression: ''
            log:printWarn(string `To: ${messageInfo(ctx).to}, MessageID: urn:uuid:${messageInfo(ctx).id}, correlation_id: ${messageInfo(ctx).correlationId}, Direction: request`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get queryNamedRequest(string request, http:Caller caller, http:Request httpRequest) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(httpRequest)};
        do {
            log:printInfo(string `To: ${messageInfo(ctx).to}, MessageID: urn:uuid:${messageInfo(ctx).id}, correlation_id: ${messageInfo(ctx).correlationId}, Direction: request, event = query-named-request`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get pathNamedRequest/[string request](http:Caller caller, http:Request httpRequest) returns error? {
        Context ctx = {variables: {}, caller: caller, message: newMessageInfo(httpRequest)};
        do {
            log:printInfo(string `To: ${messageInfo(ctx).to}, MessageID: urn:uuid:${messageInfo(ctx).id}, correlation_id: ${messageInfo(ctx).correlationId}, Direction: request, event = path-named-request`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
