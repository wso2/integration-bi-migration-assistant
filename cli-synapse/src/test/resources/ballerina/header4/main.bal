import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /clash on httpListener {
    resource function get .(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            setHeader(ctx, "X-Temp", "temp");
            check removeHeaderSequence(ctx);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
