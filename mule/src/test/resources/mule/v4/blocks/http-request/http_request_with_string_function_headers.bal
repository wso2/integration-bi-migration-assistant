import ballerina/http;
import ballerina/log;
import ballerina/time;
import ballerina/uuid;

public type Vars record {|
    string marketId?;
    string region?;
    string channel?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
    string correlationId = uuid:createType4AsString();
|};

public type HttpResponseError distinct error<record {|int statusCode; map<string[]> headers?; anydata body?;|}>;

public function demoFlow(Context ctx) {
    ctx.vars.marketId = "US";
    ctx.vars.region = "west";
    ctx.vars.channel = " web ";
    log:printInfo(string `region: ${ctx.vars?.region.toString().toUpperAscii()}`);

    // http client request
    http:Client http_request_config = check new ("orders.example.com:80");
    map<string?> headers_nilable = {
        "baseSiteId": (ctx.vars?.marketId is () ? () : ctx.vars?.marketId.toString().toLowerAscii()),
        "region": (ctx.vars?.region is () ? () : ctx.vars?.region.toString().toUpperAscii()),
        "channel": (ctx.vars?.channel is () ? () : ctx.vars?.channel.toString().trim()),
        "label": (ctx.vars?.channel.toString() + " (beta)").trim(),
        "requestedAt": time:utcToString(time:utcNow())
    };
    map<string> headers = map from string key in headers_nilable.keys()
        where headers_nilable.get(key) is string
        select [key, <string>headers_nilable.get(key)];
    if headers.keys().every(key => !key.equalsIgnoreCaseAscii("X-Correlation-ID")) {
        headers["X-Correlation-ID"] = ctx.correlationId;
    }
    http:Response clientResult0 = check http_request_config->/orders.get(headers);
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
