import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /prop on httpListener {
    resource function get run(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.variables.temp = "value";
            ctx.variables.temp = ();
            ctx.payload = {"done": true};
            check respond(ctx);
        } on fail error err {
        }
    }
}
