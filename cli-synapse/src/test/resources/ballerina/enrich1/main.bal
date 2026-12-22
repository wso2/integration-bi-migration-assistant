import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich1 on httpListener {
    resource function post restore(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.originalBody = ctx.payload;
            ctx.payload = {"replaced": true};
            ctx.payload = check bodyFromProperty(ctx.payload, ctx.variables.originalBody);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post inlineXml(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = xml `<status>NEW</status>`;
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post inlineText(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check bodyFromProperty(ctx.payload, "not a structure");
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post propertyTypes(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.plain = "abc";
            ctx.variables.asJson = {"a": 1};
            ctx.payload = check bodyFromProperty(ctx.payload, ctx.variables.asJson);
            ctx.variables.copied = check copyProperty(ctx.payload, ctx.variables.plain);
            ctx.variables.status = jsonToProperty(ctx.payload, "DONE");
            ctx.variables.count = 42;
            ctx.variables.saved\-note = xml `<note>hi</note>`;
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
