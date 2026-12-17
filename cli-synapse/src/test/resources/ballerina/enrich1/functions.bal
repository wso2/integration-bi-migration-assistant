import ballerina/http;
import ballerina/log;

function bodyFromJson(anydata payload, json value) returns anydata {
    if value is map<json>|json[] {
        return value;
    }
    log:printError("Only JSON arrays and objects can be enriched to the body");
    return payload;
}

function parseProperty(anydata value) returns anydata|error {
    if value is () {
        return error("Failed to get the source for enriching: the property is not set");
    }
    if value is string {
        json|error parsed = value.fromJsonString();
        return parsed is error ? value : parsed;
    }
    return value;
}

function setText(xml:Element element, string text) returns () {
    xml children = xml:concat();
    foreach xml item in element.getChildren() {
        if item !is xml:Text {
            children += item;
        }
    }
    element.setChildren(children + xml:createText(text));
}

function bodyFromProperty(anydata payload, anydata value) returns anydata|error {
    if value is xml {
        return value.length() == 0 ? payload : value;
    }
    if payload is xml && value is () {
        return payload;
    }
    json content = (check parseProperty(value)).toJson();
    if payload is xml:Element && content !is map<json>|json[] {
        xml:Element root = payload.clone();
        setText(root, value.toString());
        return root;
    }
    return bodyFromJson(payload, content);
}

function isJsonPayload(anydata payload) returns boolean {
    return payload is map<anydata>|anydata[] && payload !is byte[];
}

function jsonToProperty(anydata payload, anydata value) returns anydata {
    return value is string && isJsonPayload(payload) ? value.toJsonString() : value;
}

function copyProperty(anydata payload, anydata value) returns anydata|error {
    if value is xml || !isJsonPayload(payload) {
        return value;
    }
    return jsonToProperty(payload, check parseProperty(value));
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
