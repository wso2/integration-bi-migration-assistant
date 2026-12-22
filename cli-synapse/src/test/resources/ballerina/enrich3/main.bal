import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich3 on httpListener {
    resource function post remove(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check removeJson(ctx.payload, ["order", "tmp"]);
            ctx.payload = check removeJson(check removeJson(ctx.payload, ["students", "*", "modules"]), ["students", 0]);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post removeProperty(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.students = ctx.payload;
            ctx.variables.students = check removeJson(check parseProperty(ctx.variables.students), ["students", 0]);
            ctx.payload = check bodyFromProperty(ctx.payload, ctx.variables.students);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post rename(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check renameJsonKey(ctx.payload, ["user"], "name", "fullName");
            ctx.payload = check renameJsonKey(ctx.payload, ["students", "*"], "name", "firstName");
            ctx.payload = check renameJsonKey(ctx.payload, [], "old", check readJson(ctx.payload, ["newKey"]));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
