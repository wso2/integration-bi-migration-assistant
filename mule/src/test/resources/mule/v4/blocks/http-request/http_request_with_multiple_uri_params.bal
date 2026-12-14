import ballerina/http;
import ballerina/uuid;

public type Vars record {|
    string customerId?;
    string orderId?;
    string language?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
    string correlationId = uuid:createType4AsString();
|};

public type HttpResponseError distinct error<record {|int statusCode; map<string[]> headers?; anydata body?;|}>;

public function demoFlow(Context ctx) {
    ctx.vars.customerId = "C100";
    ctx.vars.orderId = "1001";
    ctx.vars.language = "en";

    // http client request
    http:Client http_request_config = check new ("https://orders.example.com:80");
    map<string?> headers_nilable = {
        "Content-Type": "application/json"
    };
    map<string> headers = map from string key in headers_nilable.keys()
        where headers_nilable.get(key) is string
        select [key, <string>headers_nilable.get(key)];
    map<string?> uriParams_nilable = {
        "customerId": ctx.vars?.customerId.toString(),
        "order-id": ctx.vars?.orderId.toString()
    };
    map<string> uriParams = map from string key in uriParams_nilable.keys()
        where uriParams_nilable.get(key) is string
        select [key, <string>uriParams_nilable.get(key)];
    map<string?> queryParams_nilable = {
        "language": ctx.vars?.language.toString()
    };
    map<string> queryParams = map from string key in queryParams_nilable.keys()
        where queryParams_nilable.get(key) is string
        select [key, <string>queryParams_nilable.get(key)];
    if headers.keys().every(key => !key.equalsIgnoreCaseAscii("X-Correlation-ID")) {
        headers["X-Correlation-ID"] = ctx.correlationId;
    }
    http:Response clientResult0 = check http_request_config->/customers/[uriParams.get("customerId")]/orders/[uriParams.get("order-id")].get(headers, params = check queryParams.cloneWithType());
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
