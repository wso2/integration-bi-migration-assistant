import ballerina/http;
import ballerina/uuid;
import ballerina/log;

function LogHeadersSeq(Context ctx) returns error? {
    log:printInfo(string `correlation_id : ${messageInfo(ctx).correlationId}, event = file-received`);
    // TODO: Unsupported Synapse mediator '<drop>' (from LogHeadersSeq.xml). Mediator not supported; manual conversion required.
    // Original Synapse:
    // <drop xmlns="http://ws.apache.org/ns/synapse"/>
}

function LogJmsSeq(Context ctx) returns error? {
    log:printInfo(string `To: ${messageInfo(ctx).to}, MessageID: urn:uuid:${messageInfo(ctx).id}, correlation_id: ${messageInfo(ctx).correlationId}, Direction: request, event = jms-received`);
    // TODO: Unsupported Synapse mediator '<drop>' (from LogJmsSeq.xml). Mediator not supported; manual conversion required.
    // Original Synapse:
    // <drop xmlns="http://ws.apache.org/ns/synapse"/>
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

function newMessageInfo(http:Request request) returns MessageInfo {
    string id = uuid:createType4AsString();
    string|http:HeaderNotFoundError activityId = request.getHeader("activityid");
    return {id, to: request.rawPath, correlationId: activityId is string ? activityId : id};
}

function messageInfo(Context ctx) returns MessageInfo {
    MessageInfo? message = ctx.message;
    if message is MessageInfo {
        return message;
    }
    string id = uuid:createType4AsString();
    MessageInfo created = {id, to: "", correlationId: id};
    ctx.message = created;
    return created;
}

function fullLogPayload(anydata payload) returns string {
    string content = "";
    if payload is byte[] {
        content = xml `<ns:binary xmlns:ns="http://ws.apache.org/commons/ns/payload">${payload.toBase64()}</ns:binary>`.toString();
    } else if payload is map<anydata>|anydata[]|int|float|decimal|boolean {
        return "Payload: " + payload.toJsonString();
    } else if payload is string {
        content = xml `<text xmlns="http://ws.apache.org/commons/ns/payload">${payload}</text>`.toString();
    } else if payload !is () {
        content = payload.toString();
    }
    string body = content == "" ? "<soapenv:Body/>" : "<soapenv:Body>" + content + "</soapenv:Body>";
    return "Envelope: <?xml version='1.0' encoding='utf-8'?><soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\">" + body + "</soapenv:Envelope>";
}
