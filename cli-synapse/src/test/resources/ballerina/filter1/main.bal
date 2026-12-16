import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /filter1 on httpListener {
    resource function post regex(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.customerType = convertToString(ctx.headers["X-Type"]);
            if re `gold|platinum`.isFullMatch(convertToString(ctx.variables.customerType)) {
                ctx.headers["X-Branch"] = "premium";
            } else {
                ctx.headers["X-Branch"] = "standard";
            }
            if re `eu-.*`.isFullMatch(convertToString(ctx.headers["X-Region"])) {
                ctx.headers["X-Region-Group"] = "europe";
                if re `yes`.isFullMatch(convertToString(ctx.headers["X-Vip"])) {
                    ctx.headers["X-Vip-Region"] = "eu";
                }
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
