import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich2 on httpListener {
    resource function post replace(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check setJson(ctx.payload, ["order", "status"], "DONE");
            ctx.payload = check setJson(ctx.payload, ["order", "items", 0], {"qty": 2});
            ctx.payload = check setJson(ctx.payload, ["students", "*", "modules"], []);
            ctx.payload = check setJson(ctx.payload, ["copy"], ctx.payload);
            ctx.payload = check setJson(ctx.payload, ["order", "line count"], 1);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post child(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check addJsonChild(ctx.payload, ["order", "items"], {"sku": "X1"});
            ctx.payload = check addJsonChild(ctx.payload, [], {"added": true});
            ctx.variables.module = "CS004";
            ctx.payload = check addJsonChild(ctx.payload, ["data", "students", 0, "modules"], check parseProperty(ctx.variables.module));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post extract(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.orderId = jsonToProperty(ctx.payload, check readJson(ctx.payload, ["order", "id"]));
            ctx.variables.names = jsonToProperty(ctx.payload, check readJson(ctx.payload, ["students", "*", "name"]));
            ctx.payload = bodyFromJson(check removeJson(ctx.payload, ["order"]), check readJson(ctx.payload, ["order"]));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post move(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check addJsonChild(check removeJson(ctx.payload, ["order", "note"]), ["notes"], check readJson(ctx.payload, ["order", "note"]));
            ctx.variables.tmp = jsonToProperty(ctx.payload, check readJson(ctx.payload, ["order", "tmp"]));
            ctx.payload = check removeJson(ctx.payload, ["order", "tmp"]);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post propertyChild(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.list = jsonToProperty(ctx.payload, check readJson(ctx.payload, ["list"]));
            ctx.variables.list = check addPropertyChild(ctx.variables.list, "\"last\"");
            ctx.payload = check setJson(ctx.payload, ["list"], check parseProperty(ctx.variables.list));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
