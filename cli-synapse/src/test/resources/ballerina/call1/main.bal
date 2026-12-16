import ballerina/log;
import ballerina/http;

configurable string auditEPUrl = "http://localhost:9000/backend/audit/log";

final http:Client auditEPClient = check new (auditEPUrl);

configurable string infoEPUrl = "http://localhost:9000/backend/info";

final http:Client infoEPClient = check new (infoEPUrl);

public listener http:Listener httpListener = new (8080);

service /info on httpListener {
    resource function get .(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.restUrlPostfix = request.rawPath.substring("/info".length());
            ctx.payload = check callEndpoint(ctx, infoEPClient, "GET", "", ctx.payload, true, false);
            ctx.payload = check callEndpoint(ctx, auditEPClient, "POST", withRestUrlPostfix("", ctx.restUrlPostfix), ctx.payload, false, true);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
