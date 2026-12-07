import ballerina/http;
import ballerina/uuid;

public type Attributes record {|
    http:Request request?;
    http:Response response?;
    map<string> uriParams = {};
|};

public type Context record {|
    anydata payload = ();
    Attributes attributes;
    string correlationId = uuid:createType4AsString();
|};

public type HttpResponseError distinct error<record {|int statusCode; map<string[]> headers?; anydata body?;|}>;

public listener http:Listener listener_config = new (8081);

service / on listener_config {
    function init() returns error? {
    }

    resource function get orders(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client backend_config = check new ("localhost:8082");
        http:Response clientResult0 = check backend_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
        check checkHttpResponseStatus(clientResult0, [[200, 299], [404, 404]]);
        ctx.payload = check clientResult0.getJsonPayload();

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }

    resource function get customers(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client backend_config = check new ("localhost:8082");
        http:Response clientResult1 = check backend_config->/customers.get(headers = {"X-Correlation-ID": ctx.correlationId});
        // TODO: fail with HttpResponseError when Mule's response validator (successStatusCodes="${backend.successCodes}") rejects the status of clientResult1
        ctx.payload = check clientResult1.getJsonPayload();

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }

    resource function get products(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client backend_config = check new ("localhost:8082");
        http:Response clientResult2 = check backend_config->/products.get(headers = {"X-Correlation-ID": ctx.correlationId});
        // TODO: fail with HttpResponseError when Mule's response validator rejects the status of clientResult2
        ctx.payload = check clientResult2.getJsonPayload();

        // TODO: UNSUPPORTED MULE BLOCK ENCOUNTERED. MANUAL CONVERSION REQUIRED.
        // ------------------------------------------------------------------------
        // <http:response-validator xmlns:http="http://www.mulesoft.org/schema/mule/http">
        //                 <http:failure-status-code-validator values="500..599"/>
        //             </http:response-validator>/n
        // ------------------------------------------------------------------------

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }

    resource function get invoices(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client backend_config = check new ("localhost:8082");
        http:Response clientResult3 = check backend_config->/invoices.get(headers = {"X-Correlation-ID": ctx.correlationId});
        // TODO: fail with HttpResponseError when Mule's response validator (successStatusCodes="299..200") rejects the status of clientResult3
        ctx.payload = check clientResult3.getJsonPayload();

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }

    resource function get payments(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client backend_config = check new ("localhost:8082");
        http:Response clientResult4 = check backend_config->/payments.get(headers = {"X-Correlation-ID": ctx.correlationId});
        // TODO: fail with HttpResponseError when Mule's response validator rejects the status of clientResult4
        ctx.payload = check clientResult4.getJsonPayload();

        // TODO: UNSUPPORTED MULE BLOCK ENCOUNTERED. MANUAL CONVERSION REQUIRED.
        // ------------------------------------------------------------------------
        // <http:response-validator xmlns:http="http://www.mulesoft.org/schema/mule/http">
        //                 <http:success-status-code-validator/>
        //             </http:response-validator>/n
        // ------------------------------------------------------------------------

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }
}

function getCorrelationId(http:Request request) returns string {
    // Mule takes the caller's X-Correlation-ID, then its MULE_CORRELATION_ID, and makes an ID when neither is sent
    string|http:HeaderNotFoundError id = request.getHeader("X-Correlation-ID");
    if id !is string {
        id = request.getHeader("MULE_CORRELATION_ID");
    }
    return id is string ? id : uuid:createType4AsString();
}

function checkHttpResponseStatus(http:Response response, int[][] successRanges = [[200, 399]]) returns HttpResponseError? {
    int statusCode = response.statusCode;
    if successRanges.some(range => statusCode >= range[0] && statusCode <= range[1]) {
        return;
    }
    map<string[]> headers = {};
    foreach string name in response.getHeaderNames() {
        string[]|http:HeaderNotFoundError values = response.getHeaders(name);
        if values is string[] {
            headers[name] = values;
        }
    }
    anydata body = ();
    string|http:ClientError text = response.getTextPayload();
    if text is string {
        // Mule keeps a body that is not sent as JSON as a string
        json|error jsonBody = response.getContentType().includes("json") ? text.fromJsonString() : text;
        body = jsonBody is json ? jsonBody : text;
    }
    return error HttpResponseError(string `HTTP request failed: ${response.reasonPhrase} (${statusCode})`, statusCode = statusCode, headers = headers, body = body);
}
