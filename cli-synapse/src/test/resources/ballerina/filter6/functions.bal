import ballerina/http;

function filterGuardSeq(Context ctx) returns error? {
    if convertToString(ctx.headers["X-Stop"]) == "yes" {
        ctx.payload = {"stopped": true};
        check respond(ctx);
        ctx.responded = true;
        return;
    }
    ctx.headers["X-Guard"] = "passed";
}

function convertToString(anydata v) returns string {
    return v.toString();
}

function unsupportedFilterCondition(string condition) returns boolean|error {
    return error("Unsupported filter condition: " + condition);
}

function convertToXml(anydata v) returns xml|error {
    if v is xml {
        return v;
    }
    if v is string {
        return xml:fromString(v);
    }
    return error("Cannot convert the given value to xml.");
}

function xpathStringOrEmpty(string|error value) returns string {
    return value is string ? value : "";
}

function respond(Context ctx) returns error? {
    http:Response response = new;
    response.setPayload(ctx.payload);
    foreach [string, string] [name, value] in ctx.headers.entries() {
        response.setHeader(name, value);
    }
    int? statusCode = ctx.statusCode;
    if statusCode is int {
        response.statusCode = statusCode;
    }
    check (<http:Caller>ctx.caller)->respond(response);
}

function emitPayload(Context ctx, http:Request request) returns error? {
    string contentType = request.getContentType();
    if contentType.startsWith("application/json") {
        ctx.payload = check request.getJsonPayload();
    } else if contentType.startsWith("application/xml") || contentType.startsWith("text/xml") {
        ctx.payload = check request.getXmlPayload();
    } else if contentType.startsWith("text/") {
        ctx.payload = check request.getTextPayload();
    } else {
        ctx.payload = check request.getBinaryPayload();
    }
}
