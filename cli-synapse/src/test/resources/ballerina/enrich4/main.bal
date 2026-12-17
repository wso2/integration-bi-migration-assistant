import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich4 on httpListener {
    resource function post replace(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check setXml(ctx.payload, ["//person", "city"], xml `<city>Kandy</city>`);
            ctx.payload = check setXml(ctx.payload, ["//person", "home"], "Galle");
            ctx.payload = check setXmlText(ctx.payload, ["people", "person", "age"], "42");
            ctx.payload = check setXmlAttribute(ctx.payload, ["//person"], "state", "active");
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post add(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.payload = check addXmlChild(ctx.payload, ["//person", "tags"], xml `<tag>new</tag>`);
            ctx.payload = check addXmlSibling(ctx.payload, ["//person"], xml `<person/>`);
            ctx.payload = check addXmlChild(ctx.payload, ["*"], xml `<footer/>`);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post namespaces(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.items = check selectXml(ctx.payload, ["//{urn:orders}order", "{urn:orders}item"]);
            ctx.payload = check addXmlChild(check removeXml(ctx.payload, ["//{urn:orders}order", "{urn:orders}note"]), ["//{urn:orders}notes"], check selectXml(ctx.payload, ["//{urn:orders}order", "{urn:orders}note"]));
            ctx.payload = check bodyFromProperty(ctx.payload, check selectXml(ctx.payload, ["//{urn:orders}order"]));
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post text(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.name = check selectXmlText(ctx.payload, ["//person", "name"], true);
            ctx.variables.whole = check selectXml(ctx.payload, ["*"]);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
