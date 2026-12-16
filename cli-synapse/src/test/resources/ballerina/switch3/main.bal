import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /switch3 on httpListener {
    resource function get seq(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check switchModeSeq(ctx);
            if ctx.responded {
                return;
            }
            ctx.payload = {"from": "caller"};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
