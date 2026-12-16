import ballerina/http;

function filterModeSeq(Context ctx) returns error? {
    if convertToString(ctx.variables.mode) == "a" {
        ctx.headers["X-Mode"] = "a";
    } else {
        ctx.headers["X-Mode"] = "other";
    }
}

function convertToString(anydata v) returns string {
    return v.toString();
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

function xpathBoolean(anydata value) returns boolean {
    if value is boolean {
        return value;
    }
    if value is int {
        return value != 0;
    }
    if value is float {
        return value != 0.0 && !value.isNaN();
    }
    return value.toString() != "";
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
