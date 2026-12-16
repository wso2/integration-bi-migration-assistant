import ballerina/log;
import ballerina/http;

configurable string alertEPUrl = "http://localhost:9000/alerts";

final http:Client alertEPClient = check new (alertEPUrl);

configurable string searchEPUrl = "http://localhost:9000/search";

final http:Client searchEPClient = check new (searchEPUrl);

public listener http:Listener httpListener = new (8080);

service /edge on httpListener {
    resource function get missing(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.restUrlPostfix = request.rawPath.substring("/edge".length());
            // TODO: Endpoint 'MissingEP' is not defined in the project; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="MissingEP"/>
            //             </call>
            fail error("Unresolved endpoint reference: 'MissingEP'");
        } on fail error err {
            ctx.variables.ERROR_MESSAGE = err.message();
            ctx.statusCode = 503;
            ctx.payload = check callEndpoint(ctx, alertEPClient, "GET", withRestUrlPostfix("", ctx.restUrlPostfix), ctx.payload, true, false);
            ctx.payload = {"fault": true};
            check respond(ctx);
        }
    }

    resource function get search/[string term](string size, http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.restUrlPostfix = request.rawPath.substring("/edge".length());
            // TODO: Endpoint 'SearchEP' uri-template placeholder '{query.param.page}' has no value here, so it expands to an empty string; set it manually if a mediator provides it at runtime.
            // Original Synapse:
            // <call blocking="true" xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="SearchEP"/>
            //                 <target type="property">searchResult</target>
            //             </call>
            ctx.variables.searchResult = check callEndpoint(ctx, searchEPClient, "GET", withRestUrlPostfix(string `/${term}?page=`, ctx.restUrlPostfix), ctx.payload, false, true);
            // TODO: The <call> source property 'undefinedProperty' is not set by any converted <property> mediator, so this <call> is not converted; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="SearchEP"/>
            //                 <source type="property">undefinedProperty</source>
            //             </call>
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function 'default alert(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            ctx.restUrlPostfix = request.rawPath.substring("/edge".length());
            // TODO: Endpoint 'AlertEP' has no method, so Synapse reuses the incoming request's method, which is not known here; GET is used.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="AlertEP"/>
            //                 <source type="inline"><alert note="`${x}`">a`b ${y}</alert></source>
            //             </call>
            ctx.payload = check callEndpoint(ctx, alertEPClient, "GET", withRestUrlPostfix("", ctx.restUrlPostfix), xml `<alert note="${"`"}${"$"}{x}${"`"}" xmlns="http://ws.apache.org/ns/synapse">a${"`"}b ${"$"}{y}</alert>`, true, false);
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
