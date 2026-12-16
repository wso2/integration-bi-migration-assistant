import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /orders on httpListener {
    resource function post create(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            if re `premium`.isFullMatch(convertToString(ctx.headers["X-Type"])) {
                ctx.variables.tier = "premium";
            } else {
                ctx.variables.tier = "standard";
            }
            ctx.payload = {"ok": true};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
