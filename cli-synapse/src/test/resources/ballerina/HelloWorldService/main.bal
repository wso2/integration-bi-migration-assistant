import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /HelloWorld on httpListener {
    resource function get .(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"Hello": "World"};
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function get status(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"Hello": "World"};
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function get status/[string id](http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"Hello": "World"};
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function get status/[string name]/[string id](string q, http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"Hello": "World"};
            check respond(ctx);
        } on fail error err {
        }
    }

    resource function get .(string p, http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            ctx.payload = {"Hello": "World"};
            check respond(ctx);
        } on fail error err {
        }
    }
}
