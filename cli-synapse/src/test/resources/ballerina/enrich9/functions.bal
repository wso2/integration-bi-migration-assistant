import ballerina/http;
import ballerina/log;

function removeJson(Context ctx) returns error? {
    ctx.payload = {"id": 2, "big": 1e400d};
}

function removeJsonHelper(Context ctx) returns error? {
    ctx.variables.cart = check removeJsonHelperHelper(check parseProperty(ctx.variables.cart), ["a"]);
    ctx.variables.copy = convertToString(ctx.variables.cart);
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

function copyJson(anydata payload) returns json|error {
    if payload is xml {
        return error("The enrich JSON path needs a JSON payload");
    }
    return payload.toJson();
}

function matchJson(json root, (string|int)[] path) returns json[]|error {
    json[] matches = [root];
    boolean anyMatch = false;
    foreach string|int step in path {
        json[] next = [];
        foreach json node in matches {
            if step == "*" {
                if node is json[] {
                    next.push(...node);
                } else if node is map<json> {
                    next.push(...node.toArray());
                }
            } else if node is map<json> && step is string && node.hasKey(step) {
                next.push(node.get(step));
            } else if node is json[] && step is int && step < node.length() {
                next.push(node[step]);
            } else if !anyMatch {
                return error(string `No results for JSON path step '${step}'`);
            }
        }
        anyMatch = anyMatch || step == "*";
        matches = next;
    }
    return matches;
}

function removeJsonHelperHelper(anydata payload, (string|int)[] path) returns anydata|error {
    json root = check copyJson(payload);
    string|int last = path[path.length() - 1];
    boolean removed = false;
    foreach json parent in check matchJson(root, path.slice(0, path.length() - 1)) {
        if last == "*" {
            if parent is json[] {
                parent.removeAll();
            } else if parent is map<json> {
                parent.removeAll();
            }
        } else if parent is map<json> && last is string && parent.hasKey(last) {
            _ = parent.remove(last);
            removed = true;
        } else if parent is json[] && last is int && last < parent.length() {
            _ = parent.remove(last);
            removed = true;
        }
    }
    if !removed && path.indexOf("*") is () {
        return error(string `No results for JSON path step '${last}'`);
    }
    return root;
}

function convertToString(anydata v) returns string {
    return v.toString();
}

function readJson(anydata payload, (string|int)[] path) returns json|error {
    json[] matches = check matchJson(check copyJson(payload), path);
    return path.indexOf("*") is int ? matches : matches[0];
}

function inlineJsonValue(anydata payload, (string|int)[] path) returns anydata|error {
    if payload is xml {
        return error("An inline json-eval needs a JSON payload");
    }
    json|error value = readJson(payload, path);
    return value is error ? "" : value is () ? () : parseProperty(value);
}

function bodyFromJson(anydata payload, json value) returns anydata {
    if value is map<json>|json[] {
        return value;
    }
    log:printError("Only JSON arrays and objects can be enriched to the body");
    return payload;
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

function addPropertyChild(anydata property, anydata value) returns anydata|error {
    if property is xml && value is xml {
        xml copy = property.clone();
        if copy is xml:Element {
            copy.setChildren(copy.getChildren() + value);
            return copy;
        }
    }
    json target = property is () ? () : (check parseProperty(property)).toJson();
    if target is json[] {
        target.push((check parseProperty(value)).toJson());
        return target;
    }
    log:printError("Cannot add a child: the property is not a JSON array or an XML element");
    return property;
}

function copyProperty(anydata payload, anydata value) returns anydata|error {
    if value is xml || !isJsonPayload(payload) {
        return value;
    }
    return jsonToProperty(payload, check parseProperty(value));
}

function copyXml(anydata payload) returns xml|error {
    if payload is xml {
        return payload.clone();
    }
    return error("The enrich XPath needs an XML payload");
}

function collectXml(xml:Element? parent, xml:Element element, string[] path, boolean anyDepth, [xml:Element?, xml:Element][] matches) returns () {
    if path[0] == "*" || element.getName() == path[0] {
        if path.length() == 1 {
            matches.push([parent, element]);
        } else {
            foreach xml:Element child in element.elementChildren() {
                collectXml(element, child, path.slice(1), false, matches);
            }
        }
    }
    if anyDepth {
        foreach xml:Element child in element.elementChildren() {
            collectXml(element, child, path, true, matches);
        }
    }
}

function matchXml(xml root, string[] path) returns [xml:Element?, xml:Element][] {
    [xml:Element?, xml:Element][] matches = [];
    boolean anyDepth = path[0].startsWith("//");
    string[] steps = anyDepth ? [path[0].substring(2), ...path.slice(1)] : path;
    foreach xml:Element element in root.elements() {
        collectXml((), element, steps, anyDepth, matches);
    }
    return matches;
}

function isEmptySource(anydata value) returns boolean {
    boolean isEmpty = value is () || (value is xml && value.length() == 0);
    if isEmpty {
        log:printError("Cannot enrich the message from an empty source");
    }
    return isEmpty;
}

function directText(xml:Element element) returns string {
    string text = "";
    foreach xml item in element.getChildren() {
        if item is xml:Text {
            text += item.data();
        }
    }
    return text;
}

function replaceFirstText(xml:Element element, xml replacement) returns () {
    xml children = xml:concat();
    boolean removed = false;
    foreach xml item in element.getChildren() {
        if item is xml:Text && !removed {
            removed = true;
        } else {
            children += item;
        }
    }
    element.setChildren(children + replacement);
}

function setXmlText(anydata payload, string[] path, anydata value) returns xml|error {
    xml root = check copyXml(payload);
    if isEmptySource(value) {
        return root;
    }
    foreach [xml:Element?, xml:Element] [_, element] in matchXml(root, path) {
        if directText(element) != "" {
            if value is xml {
                replaceFirstText(element, value.get(0));
            } else {
                setText(element, value.toString());
            }
            return root;
        }
    }
    return error("Invalid Target object to be enriched");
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
