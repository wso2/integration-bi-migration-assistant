import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /syn on httpListener {
    resource function get r(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.variables.synProp = "hi";
            ctx.variables.defProp = 7;
            check respond(ctx);
        } on fail error err {
        }
    }
}
