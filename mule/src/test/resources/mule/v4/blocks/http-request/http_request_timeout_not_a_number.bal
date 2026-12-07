import ballerina/http;
import ballerina/uuid;

public type Vars record {|
    int timeout?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
    string correlationId = uuid:createType4AsString();
|};

public type HttpResponseError distinct error<record {|int statusCode; map<string[]> headers?; anydata body?;|}>;

configurable string http_timeout = "10000";

public function propertyTimeoutFlow(Context ctx) {

    // http client request

    // TODO: failed to convert responseTimeout ${http.timeout}
    http:Client http_request_config = check new ("https://orders.example.com:80");
    http:Response clientResult0 = check http_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
    check checkHttpResponseStatus(clientResult0);
    ctx.payload = check clientResult0.getJsonPayload();
}

public function expressionTimeoutFlow(Context ctx) {
    ctx.vars.timeout = 5000;

    // http client request

    // TODO: failed to convert responseTimeout #[vars.timeout]
    http:Client http_request_config = check new ("https://orders.example.com:80");
    http:Response clientResult1 = check http_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
    check checkHttpResponseStatus(clientResult1);
    ctx.payload = check clientResult1.getJsonPayload();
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
