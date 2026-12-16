import ballerina/log;
import ballerina/http;

configurable string echoEPUrl = "http://localhost:9000/api/echo";

final http:Client echoEPClient = check new (echoEPUrl);

configurable string itemsEPUrl = "http://localhost:9000/api/items";

final http:Client itemsEPClient = check new (itemsEPUrl);

public listener http:Listener httpListener = new (8080);

service /shop on httpListener {
    resource function get items/[string id](string view, http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.restUrlPostfix = request.rawPath.substring("/shop".length());
            ctx.payload = check callEndpoint(ctx, itemsEPClient, "GET", string `/${id}?view=${view}`, ctx.payload, true, false);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post echo(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.restUrlPostfix = request.rawPath.substring("/shop".length());
            ctx.payload = check callEndpoint(ctx, echoEPClient, "POST", withRestUrlPostfix("", ctx.restUrlPostfix), ctx.payload, true, false);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
