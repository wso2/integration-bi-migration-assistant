import ballerina/log;
import ballerina/http;

configurable string greetingEPUrl = "http://localhost:9000/greetings";

final http:Client greetingEPClient = check new (greetingEPUrl, {timeout: 10});

public listener http:Listener httpListener = new (8080);

service /hello on httpListener {
    resource function get .(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.payload = {"hello": "world"};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
