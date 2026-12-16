import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /switch4 on httpListener {
    resource function get expression(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            // TODO: Unsupported Synapse switch source (from api.xml). The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <switch source="${payload.request.symbol}"/>
            match check unsupportedSwitchSource("<switch source=\"${payload.request.symbol}\"/>") {
                "IBM" => {
                    ctx.headers["X-Branch"] = "ibm";
                }
                _ => {
                    ctx.headers["X-Branch"] = "other";
                }
            }
            // TODO: Unsupported Synapse switch source (from api.xml). The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <switch source="json-eval($.request.symbol)"/>
            match check unsupportedSwitchSource("<switch source=\"json-eval($.request.symbol)\"/>") {
                "MSFT" => {
                    ctx.headers["X-Json"] = "msft";
                }
            }
            ctx.payload = {"ok": true};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get cases(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            // TODO: Ignored Synapse switch child (from api.xml). MI never executes this child of <switch>: only <case> elements and the first <default> are read; manual review required.
            // Original Synapse:
            // <property name="X-Stray" scope="transport" value="never" xmlns="http://ws.apache.org/ns/synapse"/>

            // TODO: Ignored Synapse switch child (from api.xml). MI never executes this child of <switch>: only <case> elements and the first <default> are read; manual review required.
            // Original Synapse:
            // <default xmlns="http://ws.apache.org/ns/synapse">
            //                     <property name="X-Branch" scope="transport" value="second-default"/>
            //                 </default>

            // TODO: Unsupported Synapse switch case (from api.xml). The case regex has no Ballerina translation; the generated case fails at runtime when reached until it is rewritten manually.
            // Original Synapse:
            // <case/>

            // TODO: Unsupported Synapse switch case (from api.xml). The case regex has no Ballerina translation; the generated case fails at runtime when reached until it is rewritten manually.
            // Original Synapse:
            // <case regex="a`.*"/>

            // TODO: Unsupported Synapse switch case (from api.xml). The case regex has no Ballerina translation; the generated case fails at runtime when reached until it is rewritten manually.
            // Original Synapse:
            // <case regex="\d+(?=px)"/>

            // Unreachable Synapse switch case dropped: earlier cases already match every value of its regex, so MI never runs it.
            // Original Synapse:
            // <case regex=""/>
            match convertToOptionalString(ctx.headers["X-Code"]) {
                var switchValue if switchValue is string && re `\p{Lu}+`.isFullMatch(switchValue) => {
                    ctx.headers["X-Branch"] = "upper";
                }
                var switchValue if switchValue is string && check unsupportedSwitchCase("<case/>") => {
                    ctx.headers["X-Branch"] = "no-regex";
                }
                var switchValue if switchValue is string && check unsupportedSwitchCase("<case regex=\"a`.*\"/>") => {
                    ctx.headers["X-Branch"] = "backtick";
                }
                var switchValue if switchValue is string && check unsupportedSwitchCase("<case regex=\"\\d+(?=px)\"/>") => {
                    ctx.headers["X-Branch"] = "lookahead";
                }
                "" => {
                    ctx.headers["X-Branch"] = "empty";
                }
                _ => {
                    ctx.headers["X-Branch"] = "first-default";
                }
            }
            ctx.headers["X-Always"] = "yes";
            // TODO: Unsupported Synapse switch source (from api.xml). The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <switch/>
            _ = check unsupportedSwitchSource("<switch/>");
            ctx.headers["X-No-Source"] = "default";
            // TODO: Unsupported Synapse switch source (from api.xml). The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.
            // Original Synapse:
            // <switch/>
            match check unsupportedSwitchSource("<switch/>") {
                "x" => {
                    ctx.headers["X-Missing"] = "x";
                }
            }
            ctx.payload = {"ok": true};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
