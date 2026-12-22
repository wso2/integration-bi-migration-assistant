import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /order  on httpListener {
    resource function get process(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"msg": "processing"};
            orderMediator(ctx);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
