import ballerina/data.xmldata;
import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /filter5 on httpListener {
    resource function post operands(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.variables.mode = convertToString(check xmldata:transform(check convertToXml(ctx.payload), `//req/mode`, string));
            ctx.variables.enabled = false;
            check filterModeSeq(ctx);
            if xpathBoolean(ctx.variables.enabled) {
                ctx.headers["X-Enabled"] = "yes";
            }
            if (ctx.payload is () ? false : check xmldata:transform(check convertToXml(ctx.payload), `boolean(//req/missing)`, boolean)) {
                ctx.headers["X-Missing"] = "present";
            } else {
                ctx.headers["X-Missing"] = "absent";
            }
            if convertToString(ctx.statusCode) == "200" || xpathBoolean(ctx.payload) {
                ctx.headers["X-Operands"] = "yes";
            }
            if re `gold`.isFullMatch(convertToString((ctx.payload is () ? "" : xpathStringOrEmpty(xmldata:transform(check convertToXml(ctx.payload), `//req/type`, string))))) {
                ctx.headers["X-Gold"] = "yes";
            }
            if convertToString(ctx.variables.neverSet) == "x" {
                ctx.headers["X-Never"] = "yes";
            }
            check respond(ctx);
        } on fail error err {
            ctx.variables.ERROR_MESSAGE = err.message();
            if re `debug`.isFullMatch(convertToString(ctx.variables.mode)) {
                ctx.headers["X-Debug"] = "yes";
            }
            check respond(ctx);
        }
    }
}
