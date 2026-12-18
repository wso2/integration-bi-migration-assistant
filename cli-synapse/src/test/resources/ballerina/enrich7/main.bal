import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /enrich7 on httpListener {
    resource function post paths(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            // TODO: Unsupported Synapse enrich (from enrich7.xml). The path '$..name' is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source xpath="json-eval($..name)"/>
            //                 <target property="a" type="property"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). The path '//a[1]/b' is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source xpath="//a[1]/b"/>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). The path '//x:a' is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source xpath="//x:a"/>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). MI ignores an attribute used as the source.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source xpath="//a/@id"/>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). Adding a child through a wildcard path is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": 1}</source>
            //                 <target action="child" xpath="json-eval($.a[*])"/>
            //             </enrich>
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post inline(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            // TODO: Unsupported Synapse enrich (from enrich7.xml). An inline source read from a local entry or registry key is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source key="gov:config.json" type="inline"/>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). The inline source is not strict JSON, or uses an expression or a number that is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{unquoted: 1}</source>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). The inline source is not strict JSON, or uses an expression or a number that is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": {//b}}</source>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). Expressions inside inline XML are not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline"><a xmlns="">{$ctx:b}</a></source>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). JSON or an expression cannot be put into an XML target.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": 1}</source>
            //                 <target xpath="//a"/>
            //             </enrich>
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function post combinations(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            // TODO: Unsupported Synapse enrich (from enrich7.xml). MI does not accept the source type 'body' with the target type 'body'.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="body"/>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). MI does not accept the source type 'envelope' with the target type 'body'.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="envelope"/>
            //                 <target type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). MI does not accept the 'remove' action with the source type 'inline' and the target type 'body'.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": 1}</source>
            //                 <target action="remove" type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). A body target only supports the 'replace' action, or 'child' with an XML source.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": 1}</source>
            //                 <target action="sibling" type="body"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). MI does not support the 'sibling' action on JSON; use 'child'.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": 1}</source>
            //                 <target action="sibling" xpath="json-eval($.b)"/>
            //             </enrich>

            // TODO: Unsupported Synapse enrich (from enrich7.xml). The 'variable' target is not supported.
            // Original Synapse:
            // <enrich xmlns="http://ws.apache.org/ns/synapse">
            //                 <source type="inline">{"a": 1}</source>
            //                 <target type="variable" variable="v"/>
            //             </enrich>
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
