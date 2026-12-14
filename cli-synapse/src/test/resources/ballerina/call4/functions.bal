import ballerina/http;

function fetchUser(Context ctx) returns error? {
    // TODO: Endpoint 'UsersEP' uri-template placeholder '{uri.var.userId}' has no value here; with no uri.var.* or query.param.* property set, Synapse sends the uri-template unexpanded, which is kept. Set it manually if a mediator provides it at runtime.
    // Original Synapse:
    // <call xmlns="http://ws.apache.org/ns/synapse">
    //         <endpoint key="UsersEP"/>
    //     </call>

    // TODO: Endpoint 'UsersEP' has no method, so Synapse reuses the incoming request's method, which is not known here; GET is used.
    // Original Synapse:
    // <call xmlns="http://ws.apache.org/ns/synapse">
    //         <endpoint key="UsersEP"/>
    //     </call>
    ctx.payload = check callEndpoint(ctx, usersEPClient, "GET", withRestUrlPostfix("/{uri.var.userId}/profile", ctx.restUrlPostfix), ctx.payload, true, false);
}

function withRestUrlPostfix(string path, string postfix) returns string {
    if postfix == "" {
        return path;
    }
    if path.endsWith("/") && postfix.startsWith("/") {
        return path + postfix.substring(1);
    }
    if path.endsWith("/") && postfix.startsWith("?") {
        return path.substring(0, path.length() - 1) + postfix;
    }
    if !path.endsWith("/") && !postfix.startsWith("/") && !postfix.startsWith("?") {
        return path + "/" + postfix;
    }
    return path + postfix;
}

function callEndpoint(Context ctx, http:Client httpClient, string method, string path, anydata payload, boolean copyResponseHeaders, boolean failOnErrorStatus, string? contentType = ()) returns anydata|error {
    http:Request request = new;
    if payload !is () {
        request.setPayload(payload, contentType);
    }
    foreach [string, string] [name, value] in ctx.headers.entries() {
        request.setHeader(name, value);
    }
    http:Response response = check httpClient->execute(method, path, request);
    ctx.statusCode = response.statusCode;
    if failOnErrorStatus && (response.statusCode < 200 || response.statusCode >= 300) && [400, 409, 500].indexOf(response.statusCode) is () {
        return error(string `Transport error: ${response.statusCode}`);
    }
    if copyResponseHeaders {
        map<string> headers = {};
        foreach string name in response.getHeaderNames() {
            if ["content-length", "content-type", "content-encoding", "transfer-encoding", "connection", "keep-alive", "date", "server"].indexOf(name.toLowerAscii()) is () {
                headers[name] = check response.getHeader(name);
            }
        }
        ctx.headers = headers;
    }
    string responseContentType = response.getContentType();
    if responseContentType == "" {
        return ();
    }
    if responseContentType.startsWith("application/json") {
        return response.getJsonPayload();
    }
    if responseContentType.startsWith("application/xml") || responseContentType.startsWith("text/xml") {
        return response.getXmlPayload();
    }
    if responseContentType.startsWith("text/") {
        return response.getTextPayload();
    }
    return response.getBinaryPayload();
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
