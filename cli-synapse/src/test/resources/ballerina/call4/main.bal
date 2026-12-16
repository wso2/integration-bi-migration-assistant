import ballerina/log;
import ballerina/http;

configurable string usersEPUrl = "http://localhost:9000/users";

final http:Client usersEPClient = check new (usersEPUrl);

public listener http:Listener httpListener = new (8080);

service /users on httpListener {
    resource function 'default profile(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.restUrlPostfix = request.rawPath.substring("/users".length());
            check fetchUser(ctx);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
