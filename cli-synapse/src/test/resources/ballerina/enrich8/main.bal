import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich8 on httpListener {
    resource function post moveKey(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check renameJsonKey(check removeJsonHelper(ctx.payload, ["newKey"]), [], "old", check readJson(ctx.payload, ["newKey"]));
            check removeJson(ctx);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post moveXml(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check addXmlChild(check removeXml(ctx.payload, ["//a", "b"]), ["*"], check selectXml(ctx.payload, ["//a", "b"]));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post neverSet(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = {"format": (ctx.variables.MESSAGE_FORMAT ?: "").toString(), "big": 12345678901234567890d};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
