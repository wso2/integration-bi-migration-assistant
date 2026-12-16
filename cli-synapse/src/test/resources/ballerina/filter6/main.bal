import ballerina/data.xmldata;
import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /filter6 on httpListener {
    resource function post edge(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            check filterGuardSeq(ctx);
            if ctx.responded {
                return;
            }
            if re `(?i:gold)`.isFullMatch(convertToString(ctx.headers["X-Tier"])) {
                ctx.headers["X-Gold"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter source="$trp:X-Tier" regex="a++"/>
            if check unsupportedFilterCondition("<filter source=\"$trp:X-Tier\" regex=\"a++\"/>") {
                ctx.headers["X-Possessive"] = "yes";
            }
            if (ctx.variables.orderData is () ? false : check xmldata:transform(check convertToXml(ctx.variables.orderData), `boolean(//id)`, boolean)) {
                ctx.headers["X-Order"] = "yes";
            }
            if re `open`.isFullMatch(convertToString((ctx.variables.orderData is () ? "" : xpathStringOrEmpty(xmldata:transform(check convertToXml(ctx.variables.orderData), `/status`, string))))) {
                ctx.headers["X-Open"] = "yes";
            }
            if convertToString(ctx.variables.mode) == "a\nb" {
                ctx.headers["X-Multiline"] = "yes";
            }
            ctx.payload = {"done": true};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
