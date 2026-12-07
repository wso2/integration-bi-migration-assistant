import ballerina/http;
import ballerina/uuid;

public type Vars record {|
    string orderId?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
    string correlationId = uuid:createType4AsString();
|};

public type HttpResponseError distinct error<record {|int statusCode; map<string[]> headers?; anydata body?;|}>;

public function demoFlow(Context ctx) {
    ctx.vars.orderId = "1640006670";

    // http client request
    http:Client order\-hybris\-sapi\-http\-request\-configuration = check new ("http://localhost:8084/order-hybris-sapi-v1", timeout = 10);
    map<string?> uriParams_nilable = {
        "id": ctx.vars?.orderId.toString()
    };
    map<string> uriParams = map from string key in uriParams_nilable.keys()
        where uriParams_nilable.get(key) is string
        select [key, <string>uriParams_nilable.get(key)];
    http:Response clientResult0 = check order\-hybris\-sapi\-http\-request\-configuration->/orders/[uriParams.get("id")].get(headers = {"X-Correlation-ID": ctx.correlationId});
    check checkHttpResponseStatus(clientResult0);
    ctx.payload = check clientResult0.getJsonPayload();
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
