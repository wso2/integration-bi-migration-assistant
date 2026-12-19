import ballerina/http;
import ballerina/log;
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

public type APP__DENIED distinct error;

public type HTTP__CLIENT_SECURITY distinct error;

public type MULE__SECURITY distinct error;

public listener http:Listener listener_config = new (8081);

service / on listener_config {
    function init() returns error? {
    }

    resource function get orders(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};
        do {

            // http client request
            http:Client backend_config = check new ("localhost:8082");
            http:Response clientResult0 = check backend_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
            check checkHttpResponseStatus(clientResult0);
            ctx.payload = check clientResult0.getJsonPayload();
        } on fail error err {
            // TODO: if conditions may require some manual adjustments
            if err is HttpResponseError && err.detail().statusCode is 404 {

                // on-error-propagate

                log:printError("Orders not found");
                http:Response response = <http:Response>ctx.attributes.response;
                response.statusCode = 500;
            } else if (err is APP__DENIED || err is HttpResponseError && err.detail().statusCode is 401|403) {
                // on-error-propagate
                log:printError("Access denied");
                http:Response response = <http:Response>ctx.attributes.response;
                response.statusCode = 500;
            } else if err is HttpResponseError && err.detail().statusCode is 500 && err.message() == "#[error.description contains 'timeout']" {
                // on-error-propagate
                log:printError("Backend timed out");
                http:Response response = <http:Response>ctx.attributes.response;
                response.statusCode = 500;
            } else {

                // on-error-propagate

                fail error HttpResponseError("Backend failed", statusCode = 503);
            }
        }

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }

    resource function get security(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};
        do {

            // http client request
            http:Client backend_config = check new ("localhost:8082");
            http:Response clientResult1 = check backend_config->/accounts.get(headers = {"X-Correlation-ID": ctx.correlationId});
            check checkHttpResponseStatus(clientResult1);
            ctx.payload = check clientResult1.getJsonPayload();
            fail error HTTP__CLIENT_SECURITY("Client not allowed");
        } on fail error err {
            // TODO: if conditions may require some manual adjustments
            if (err is HTTP__CLIENT_SECURITY || err is HttpResponseError && err.detail().statusCode is 401|403) {

                // on-error-continue

                log:printError("Client security error");
            } else if (err is MULE__SECURITY || err is HttpResponseError && err.detail().statusCode is 401|403) {
                // on-error-continue
                log:printError("Security error");
            } else {
                fail err;
            }
        }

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
