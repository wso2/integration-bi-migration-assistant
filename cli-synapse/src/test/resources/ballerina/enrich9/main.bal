import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich9 on httpListener {
    resource function post dynamicBody(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check bodyFromProperty(ctx.payload, check inlineJsonValue(ctx.payload, ["replacement"]));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post properties(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.list = [].toString();
            ctx.variables.list = check addPropertyChild(ctx.variables.list, (check readJson(ctx.payload, ["value"])).toJsonString());
            ctx.variables.basket = check addPropertyChild(ctx.variables.basket, check copyProperty(ctx.payload, ctx.variables.list));
            // TODO: Unsupported Synapse enrich (from enrich9.xml). MI does not accept the 'remove' action with the source type 'custom' and the target type 'variable'.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                     <source xpath="json-eval($.a)"/>
            //                     <target action="remove" property="list" type="variable"/>
            //                 </enrich>
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post textToElement(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check setXmlText(ctx.payload, ["//item"], xml `<new/>`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
