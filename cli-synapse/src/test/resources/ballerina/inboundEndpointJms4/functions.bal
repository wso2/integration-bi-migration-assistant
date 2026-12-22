import ballerina/http;

function JMSErrorSeq() returns error? {
    // TODO: Unsupported Synapse mediator '<log>' (from JMSErrorSeq.xml). Mediator not supported; manual conversion required.
    // Original Synapse:
    // <log category="ERROR" xmlns="http://ws.apache.org/ns/synapse">
    //         <message>JMS error: ${properties.synapse.ERROR_CODE} - ${properties.synapse.ERROR_MESSAGE}</message>
    //     </log>

    // TODO: Unsupported Synapse mediator '<drop>' (from JMSErrorSeq.xml). Mediator not supported; manual conversion required.
    // Original Synapse:
    // <drop xmlns="http://ws.apache.org/ns/synapse"/>
}

function JMSInjectingSeq() returns error? {
    // TODO: Unsupported Synapse mediator '<log>' (from JMSInjectingSeq.xml). Mediator not supported; manual conversion required.
    // Original Synapse:
    // <log category="INFO" logFullPayload="true" xmlns="http://ws.apache.org/ns/synapse">
    //         <message>JMS message received: ${payload}</message>
    //     </log>

    // TODO: Unsupported Synapse mediator '<drop>' (from JMSInjectingSeq.xml). Mediator not supported; manual conversion required.
    // Original Synapse:
    // <drop xmlns="http://ws.apache.org/ns/synapse"/>
}

function respond(Context ctx) returns error? {
    http:Response response = new;
    response.setPayload(ctx.payload);
    foreach [string, string] [name, value] in ctx.headers.entries() {
        if ["content-type", "content-length", "transfer-encoding", "connection", "keep-alive", "user-agent", "date", "server"].indexOf(name.toLowerAscii()) is () {
            response.setHeader(name, value);
        }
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

function getHeader(Context ctx, string name) returns string? {
    foreach [string, string] [key, value] in ctx.headers.entries() {
        if key.equalsIgnoreCaseAscii(name) {
            return value;
        }
    }
    return ();
}

function setHeader(Context ctx, string name, string value) {
    foreach string key in ctx.headers.keys() {
        if key.equalsIgnoreCaseAscii(name) {
            ctx.headers[key] = value;
            return;
        }
    }
    ctx.headers[name] = value;
}

function copyRequestHeaders(Context ctx, http:Request request) {
    foreach string name in request.getHeaderNames() {
        string|http:HeaderNotFoundError value = request.getHeader(name);
        if value is string {
            setHeader(ctx, name, value);
        }
    }
}
