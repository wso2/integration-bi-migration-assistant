import ballerina/log;
import ballerina/http;

configurable string operatorEPUrl = "http://localhost:9000/files";

final http:Client operatorEPClient = check new (operatorEPUrl);

configurable string stockEPUrl = "http://localhost:9000/stock";

final http:Client stockEPClient = check new (stockEPUrl);

public listener http:Listener httpListener = new (8080);

service /unsupported on httpListener {
    resource function get .(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.restUrlPostfix = request.rawPath.substring("/unsupported".length());
            // TODO: A <call> with an inline <endpoint> is not converted; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint>
            //                     <http method="get" uri-template="http://localhost:9000/inline"/>
            //                 </endpoint>
            //             </call>

            // TODO: A <call> with an <endpoint key-expression> resolved per message is not converted; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key-expression="get-property('epKey')"/>
            //             </call>

            // TODO: A <call> with no <endpoint> is not converted; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse"/>

            // TODO: Endpoint 'LegacyAddressEP' was not converted to an http:Client (see its own report entry), so this <call> is not converted; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="LegacyAddressEP"/>
            //             </call>

            // TODO: Endpoint 'OperatorEP' uri-template placeholder '{+uri.var.path}' uses an RFC 6570 operator or modifier, so this <call> is not converted; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="OperatorEP"/>
            //             </call>

            // TODO: A <call> source of type 'custom' is not supported (only body, property and inline); manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="StockEP"/>
            //                 <source type="custom">//order</source>
            //             </call>

            // TODO: A <call> target of type 'variable' is not supported (only body and property); manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="StockEP"/>
            //                 <target type="variable">stock</target>
            //             </call>

            // TODO: The <call> attribute axis2xml="/opt/conf/axis2_client.xml" configures a custom Axis2 client, which has no http:Client equivalent; it is ignored.
            // Original Synapse:
            // <call axis2xml="/opt/conf/axis2_client.xml" blocking="true" xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="StockEP"/>
            //             </call>
            ctx.payload = check callEndpoint(ctx, stockEPClient, "GET", withRestUrlPostfix("", ctx.restUrlPostfix), ctx.payload, false, true);
            // TODO: Endpoint 'MissingEP' is not defined in the project; manual conversion required.
            // Original Synapse:
            // <call xmlns="http://ws.apache.org/ns/synapse">
            //                 <endpoint key="MissingEP"/>
            //             </call>
            fail error("Unresolved endpoint reference: 'MissingEP'");
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
