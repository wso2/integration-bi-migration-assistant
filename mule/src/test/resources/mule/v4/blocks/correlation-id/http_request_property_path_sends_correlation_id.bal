import ballerina/http;
import ballerina/lang.regexp;
import ballerina/url;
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

configurable string orders_path = "/orders";
public listener http:Listener listener_config = new (8081);

service / on listener_config {
    function init() returns error? {
    }

    resource function default property\-path(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client request_config = check new ("localhost:8082");
        string queryPath = check pathBuilder0(string `${orders_path}`, {}, {});
        http:Response clientResult0 = check request_config->get(queryPath, headers = {"X-Correlation-ID": ctx.correlationId});
        check checkHttpResponseStatus(clientResult0);
        ctx.payload = check clientResult0.getJsonPayload();

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }

    resource function default property\-path\-with\-headers(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}, correlationId: getCorrelationId(request)};

        // http client request
        http:Client request_config = check new ("localhost:8082");
        map<string?> headers_nilable = {"accept": "application/json"};
        map<string> headers = map from string key in headers_nilable.keys()
            where headers_nilable.get(key) is string
            select [key, <string>headers_nilable.get(key)];
        if headers.keys().every(key => !key.equalsIgnoreCaseAscii("X-Correlation-ID")) {
            headers["X-Correlation-ID"] = ctx.correlationId;
        }
        string queryPath = check pathBuilder1(string `${orders_path}`, {}, {});
        http:Response clientResult1 = check request_config->get(queryPath, headers);
        check checkHttpResponseStatus(clientResult1);
        ctx.payload = check clientResult1.getJsonPayload();

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }
}

function pathBuilder0(string path, map<string> uriParams, map<string> queryParams) returns string|error {
    // TODO: Instead try to use clientResult0->request_config./basePath/.get
    string requestPath = path;
    foreach var [key, value] in uriParams.entries() {
        requestPath = regexp:replaceAll(check regexp:fromString(string `\{${key}\}`), requestPath, value);
    }
    string[] queryParts = [];
    foreach var [key, value] in queryParams.entries() {
        queryParts.push(string `${check url:encode(key, "UTF-8")}=${check url:encode(value, "UTF-8")}`);
    }
    if queryParts.length() > 0 {
        requestPath += (requestPath.includes("?") ? "&" : "?") + string:'join("&", ...queryParts);
    }
    return requestPath;
}

function pathBuilder1(string path, map<string> uriParams, map<string> queryParams) returns string|error {
    // TODO: Instead try to use clientResult1->request_config./basePath/.get
    string requestPath = path;
    foreach var [key, value] in uriParams.entries() {
        requestPath = regexp:replaceAll(check regexp:fromString(string `\{${key}\}`), requestPath, value);
    }
    string[] queryParts = [];
    foreach var [key, value] in queryParams.entries() {
        queryParts.push(string `${check url:encode(key, "UTF-8")}=${check url:encode(value, "UTF-8")}`);
    }
    if queryParts.length() > 0 {
        requestPath += (requestPath.includes("?") ? "&" : "?") + string:'join("&", ...queryParts);
    }
    return requestPath;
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
