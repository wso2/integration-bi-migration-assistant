import ballerina/http;
import ballerina/uuid;

public type Context record {|
    anydata payload = ();
    string correlationId = uuid:createType4AsString();
|};

public type HttpResponseError distinct error<record {|int statusCode; map<string[]> headers?; anydata body?;|}>;

public function configTimeoutFlow(Context ctx) {

    // http client request
    http:Client timeout_request_config = check new ("https://orders.example.com:80", timeout = 5);
    http:Response clientResult0 = check timeout_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
    check checkHttpResponseStatus(clientResult0);
    ctx.payload = check clientResult0.getJsonPayload();
}

public function requestTimeoutFlow(Context ctx) {

    // http client request
    http:Client timeout_request_config = check new ("https://orders.example.com:80", timeout = 2.5);
    http:Response clientResult1 = check timeout_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
    check checkHttpResponseStatus(clientResult1);
    ctx.payload = check clientResult1.getJsonPayload();
}

public function defaultTimeoutFlow(Context ctx) {

    // http client request
    http:Client default_request_config = check new ("https://orders.example.com:80", timeout = 20);
    http:Response clientResult2 = check default_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
    check checkHttpResponseStatus(clientResult2);
    ctx.payload = check clientResult2.getJsonPayload();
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
