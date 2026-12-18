import ballerina/data.xmldata;
import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /header on httpListener {
    resource function get set(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.headers["X-Static"] = "v1";
            ctx.headers["X-Quoted"] = "say \"hi\"";
            ctx.headers["X-Empty"] = "";
            ctx.headers["X-Number"] = "42";
            ctx.headers["X-Both"] = "fromValue";
            ctx.headers["X-Copy"] = convertToString(ctx.headers["X-In"]);
            ctx.variables.orderId = 42.toString();
            ctx.headers["X-Ctx"] = convertToString(ctx.variables.orderId);
            ctx.payload = {"status": "ok"};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post xpath(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.headers["X-Id"] = convertToString(check xmldata:transform(check convertToXml(ctx.payload), `//id`, string));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get remove(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.headers["X-Temp"] = "temp";
            removeHeader(ctx, "x-temp");
            removeHeader(ctx, "X-Drop");
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
