import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /filter4 on httpListener {
    resource function post unsupported(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter xpath="${payload.age > 18}"/>
            if check unsupportedFilterCondition("<filter xpath=\"${payload.age > 18}\"/>") {
                ctx.headers["X-Adult"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter xpath="json-eval($.active)"/>
            if check unsupportedFilterCondition("<filter xpath=\"json-eval($.active)\"/>") {
                ctx.headers["X-Active"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter xpath="$trp:X-Count > 5"/>
            if check unsupportedFilterCondition("<filter xpath=\"$trp:X-Count > 5\"/>") {
                ctx.headers["X-Many"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter xpath="  "/>
            if check unsupportedFilterCondition("<filter xpath=\"  \"/>") {
                ctx.headers["X-Blank"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter xpath="$trp:A|$trp:B = 'x'"/>
            if check unsupportedFilterCondition("<filter xpath=\"$trp:A|$trp:B = 'x'\"/>") {
                ctx.headers["X-Union"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter source="$trp:X-Type" regex="a`b"/>
            if check unsupportedFilterCondition("<filter source=\"$trp:X-Type\" regex=\"a`b\"/>") {
                ctx.headers["X-Backtick"] = "yes";
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter source="$trp:X-Type" regex="a${b}"/>
            if check unsupportedFilterCondition("<filter source=\"$trp:X-Type\" regex=\"a${b}\"/>") {
                ctx.headers["X-Interpolation"] = "yes";
            }
            // TODO: Ignored Synapse filter child (from api.xml). MI never executes this child of <filter>: mediators next to a <then> or inside a <then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at deploy time; manual review required.
            // Original Synapse:
            // <property name="X-Dropped" scope="transport" value="yes" xmlns="http://ws.apache.org/ns/synapse"/>
            if convertToString(ctx.headers["X-Go"]) == "yes" {
                check filter4Seq(ctx);
            }
            // TODO: Unsupported Synapse filter condition (from api.xml). The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <filter source="$trp:X-Type"/>
            if check unsupportedFilterCondition("<filter source=\"$trp:X-Type\"/>") {
                ctx.headers["X-Missing-Regex"] = "yes";
            }
            // TODO: Ignored Synapse filter child (from api.xml). MI never executes this child of <filter>: mediators next to a <then> or inside a <then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at deploy time; manual review required.
            // Original Synapse:
            // <property name="X-Ignored" scope="transport" value="yes" xmlns="http://ws.apache.org/ns/synapse"/>
            if re `gold`.isFullMatch(convertToString(ctx.headers["X-Type"])) {
                ctx.headers["X-Then"] = "yes";
            }
            // TODO: Ignored Synapse filter child (from api.xml). MI never executes this child of <filter>: mediators next to a <then> or inside a <then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at deploy time; manual review required.
            // Original Synapse:
            // <else xmlns="http://ws.apache.org/ns/synapse">
            //                     <property name="X-Else" scope="transport" value="yes"/>
            //                 </else>
            if re `gold`.isFullMatch(convertToString(ctx.headers["X-Type"])) {
                ctx.headers["X-Direct"] = "yes";
            }
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
