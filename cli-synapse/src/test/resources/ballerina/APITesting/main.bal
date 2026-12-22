import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /api on httpListener {
    resource function get unittest(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            setHeader(ctx, "HTTP_SC", "200");
            ctx.payload = "GET RESPONSE";
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function post unittest(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            check emitPayload(ctx, request);
            ctx.statusCode = 201;
            ctx.payload = "POST RESPONSE";
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function put unittest(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            check emitPayload(ctx, request);
            ctx.statusCode = 201;
            ctx.payload = "PUT RESPONSE";
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function delete unittest(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            check emitPayload(ctx, request);
            setHeader(ctx, "HTTP_SC", "200");
            ctx.payload = "DELETE RESPONSE";
            check respond(ctx);
        } on fail error err {
        }
    }
}
