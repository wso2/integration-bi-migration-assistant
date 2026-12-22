import ballerina/http;
import ballerina/log;

function removeJson(Context ctx) returns error? {
    ctx.payload = check removeJsonHelper(check removeJsonHelper(ctx.payload, ["a"]), ["b"]);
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

function removeJsonHelper(anydata payload, (string|int)[] path) returns anydata|error {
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

function readJson(anydata payload, (string|int)[] path) returns json|error {
    json[] matches = check matchJson(check copyJson(payload), path);
    return path.indexOf("*") is int ? matches : matches[0];
}

function renameJsonKey(anydata payload, (string|int)[] path, string key, anydata newKey) returns json|error {
    if newKey !is string|int|float|decimal|boolean {
        return error("The new key name must be a string");
    }
    json root = check copyJson(payload);
    foreach json parent in check matchJson(root, path) {
        if parent !is map<json> || !parent.hasKey(key) {
            return error(string `No JSON key '${key}' to rename`);
        }
        json value = parent.remove(key);
        parent[newKey.toString()] = value;
    }
    return root;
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

function replaceChild(xml:Element parent, xml:Element child, xml replacement) returns () {
    xml children = xml:concat();
    foreach xml item in parent.getChildren() {
        children += item === child ? replacement : item;
    }
    parent.setChildren(children);
}

function removeXml(anydata payload, string[] path) returns xml|error {
    xml root = check copyXml(payload);
    foreach [xml:Element?, xml:Element] [parent, element] in matchXml(root, path) {
        if parent is () {
            return xml:concat();
        }
        replaceChild(parent, element, xml ``);
    }
    return root;
}

function selectXml(anydata payload, string[] path) returns xml|error {
    xml selected = xml:concat();
    foreach [xml:Element?, xml:Element] [_, element] in matchXml(check copyXml(payload), path) {
        selected += element;
    }
    return selected;
}

function firstXml(xml root, string[] path) returns [xml:Element?, xml:Element]|error {
    [xml:Element?, xml:Element][] matches = matchXml(root, path);
    return matches.length() == 0 ? error("Invalid Target object to be enriched") : matches[0];
}

function isEmptySource(anydata value) returns boolean {
    boolean isEmpty = value is () || (value is xml && value.length() == 0);
    if isEmpty {
        log:printError("Cannot enrich the message from an empty source");
    }
    return isEmpty;
}

function addXmlChild(anydata payload, string[] path, anydata value) returns xml|error {
    xml root = check copyXml(payload);
    if isEmptySource(value) {
        return root;
    }
    [xml:Element?, xml:Element] [_, element] = check firstXml(root, path);
    if value is xml {
        element.setChildren(element.getChildren() + value);
    }
    return root;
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
