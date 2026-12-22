import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /HelloWorld on httpListener {
    resource function get status/[string name]/[string id](string q, http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"Hello": "World"};
            check sequence(ctx);
            check respond(ctx);
        } on fail error err {
        }
    }
}
