import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich5 on httpListener {
    resource function post template(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.vendor = "WSO2";
            ctx.variables.amount = 3;
            ctx.payload = {"vendor": check parseProperty(ctx.variables.vendor ?: ""), "amount": check parseProperty(ctx.variables.amount ?: ""), "text": (ctx.variables.amount ?: "").toString(), "label": string `v-${(ctx.variables.vendor ?: "").toString()}`, "id": check inlineJsonValue(ctx.payload, ["order", "id"]), "auth": (ctx.headers["X-Key"] ?: "").toString()};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post expressions(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.saved = convertToString(ctx.headers["X-Saved"]);
            ctx.payload = check bodyFromProperty(ctx.payload, ctx.variables.saved);
            ctx.variables.copy = ctx.variables.saved;
            ctx.variables.'key = ctx.headers["X-Key"];
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post propertyXml(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.Cars = xml `<Cars/>`;
            ctx.variables.Cars = check addPropertyChild(ctx.variables.Cars, xml `<Car>Lamborghini</Car>`);
            ctx.variables.Bus = xml `<Bus/>`;
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
