import ballerina/log;
import ballerina/http;

configurable string echoEPUrl = "http://localhost:9000/api/echo";

final http:Client echoEPClient = check new (echoEPUrl);

public listener http:Listener httpListener = new (8080);

service /payloads on httpListener {
    resource function post .(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.restUrlPostfix = request.rawPath.substring("/payloads".length());
            ctx.variables.greeting = "hello";
            ctx.payload = check callEndpoint(ctx, echoEPClient, "POST", "", ctx.variables.greeting, true, false);
            ctx.payload = check callEndpoint(ctx, echoEPClient, "POST", "", xml `<order xmlns="http://ws.apache.org/ns/synapse"><id>1</id></order>`, true, false);
            ctx.payload = check callEndpoint(ctx, echoEPClient, "POST", "", check "{\"inline\": true}".fromJsonString(), true, false, "application/json");
            ctx.payload = check callEndpoint(ctx, echoEPClient, "POST", "", ctx.payload, true, false);
            ctx.variables.backendResponse = ctx.payload;
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function put [string... path](http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.restUrlPostfix = request.rawPath.substring("/payloads".length());
            ctx.payload = check callEndpoint(ctx, echoEPClient, "POST", withRestUrlPostfix("", ctx.restUrlPostfix), ctx.payload, false, true);
            ctx.variables.blockingResponse = ctx.payload;
            ctx.variables.inlineResponse = check callEndpoint(ctx, echoEPClient, "POST", "", xml `<order xmlns="http://ws.apache.org/ns/synapse"><id>2</id></order>`, false, false);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
