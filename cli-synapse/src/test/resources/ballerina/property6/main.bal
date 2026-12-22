import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /chain on httpListener {
    resource function get run(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            check foo(ctx);
            check respond(ctx);
        } on fail error err {
        }
    }
}
