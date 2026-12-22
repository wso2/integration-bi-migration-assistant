import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /soap on httpListener {
    resource function post .(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            copyRequestHeaders(ctx, request);
            check emitPayload(ctx, request);
            // TODO: Unsupported Synapse header 'ns:Auth' (from headerApi.xml). SOAP headers (the default scope) are not supported; manual conversion required.
            // Original Synapse:
            // <header xmlns:ns="urn:example" name="ns:Auth" value="token" xmlns="http://ws.apache.org/ns/synapse"/>

            // TODO: Unsupported Synapse header 'Action' (from headerApi.xml). SOAP headers (the default scope) are not supported; manual conversion required.
            // Original Synapse:
            // <header action="remove" name="Action" scope="default" xmlns="http://ws.apache.org/ns/synapse"/>

            // TODO: Unsupported Synapse header without a name (from headerApi.xml). SOAP headers (the default scope) are not supported; manual conversion required.
            // Original Synapse:
            // <header xmlns="http://ws.apache.org/ns/synapse">
            //                 <ns:Trace xmlns:ns="urn:example">on</ns:Trace>
            //             </header>

            // TODO: Unsupported Synapse header without a name (from headerApi.xml). A transport header without a name is not supported; manual conversion required.
            // Original Synapse:
            // <header scope="transport" xmlns="http://ws.apache.org/ns/synapse">
            //                 <x/>
            //             </header>

            // TODO: Unsupported Synapse header without a name (from headerApi.xml). A transport header without a name is not supported; manual conversion required.
            // Original Synapse:
            // <header name="" scope="transport" value="noName" xmlns="http://ws.apache.org/ns/synapse"/>
            setHeader(ctx, "X-Kept", "kept");
            // TODO: unrecognized Synapse expression: 'get-property('notDefined')'
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
