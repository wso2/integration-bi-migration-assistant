import ballerina/data.xmldata;
import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /header on httpListener {
    resource function get set(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            setHeader(ctx, "X-Static", "v1");
            setHeader(ctx, "X-Quoted", "say \"hi\"");
            setHeader(ctx, "X-Empty", "");
            setHeader(ctx, "X-Number", "42");
            setHeader(ctx, "X-Both", "fromValue");
            setHeader(ctx, "X-Copy", convertToString(getHeader(ctx, "X-In")));
            ctx.variables.orderId = 42.toString();
            setHeader(ctx, "X-Ctx", convertToString(ctx.variables.orderId));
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
            copyRequestHeaders(ctx, request);
            check emitPayload(ctx, request);
            setHeader(ctx, "X-Id", convertToString(check xmldata:transform(check convertToXml(ctx.payload), `//id`, string)));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get remove(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            setHeader(ctx, "X-Temp", "temp");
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
