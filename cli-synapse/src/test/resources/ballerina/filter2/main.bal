import ballerina/data.xmldata;
import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /filter2 on httpListener {
    resource function post xpath(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.mode = convertToString(ctx.headers["X-Mode"]);
            if convertToString(ctx.variables.mode) == "a" {
                ctx.headers["X-Eq"] = "yes";
            }
            if convertToString(ctx.headers["X-Mode"]) != "b" {
                ctx.headers["X-Neq"] = "yes";
            }
            if xpathBoolean(ctx.variables.mode) {
                ctx.headers["X-Bare"] = "yes";
            }
            if xpathBoolean(ctx.headers["X-Flag"]) {
                ctx.headers["X-Bool"] = "yes";
            }
            if convertToString(ctx.headers["X-A"]) == "on" && (convertToString(ctx.headers["X-B"]) == "on" || !(convertToString(ctx.headers["X-C"]) == "on")) {
                ctx.headers["X-Logic"] = "yes";
            } else {
                ctx.headers["X-Logic"] = "no";
            }
            if (ctx.payload is () ? false : check xmldata:transform(check convertToXml(ctx.payload), `//order/priority = 'high'`, boolean)) {
                ctx.headers["X-Priority"] = "high";
            }
            if true {
                ctx.payload = {"ok": true};
            }
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
