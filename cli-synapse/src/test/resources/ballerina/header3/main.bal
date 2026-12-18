import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /seq on httpListener {
    resource function get .(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            removeHeader2(ctx);
            check setHeaders(ctx);
            ctx.headers["X-Typed"] = "typed";
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
