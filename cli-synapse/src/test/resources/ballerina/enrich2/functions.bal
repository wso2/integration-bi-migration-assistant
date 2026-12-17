import ballerina/http;
import ballerina/log;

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

function setJson(anydata payload, (string|int)[] path, anydata value) returns json|error {
    json root = check copyJson(payload);
    string|int last = path[path.length() - 1];
    boolean updated = false;
    foreach json parent in check matchJson(root, path.slice(0, path.length() - 1)) {
        if parent is map<json> && last is string && parent.hasKey(last) {
            parent[last] = value.toJson();
            updated = true;
        } else if parent is json[] && last is int && last < parent.length() {
            parent[last] = value.toJson();
            updated = true;
        }
    }
    if !updated {
        return error(string `No results for JSON path step '${last}'`);
    }
    return root;
}

function addJsonChild(anydata payload, (string|int)[] path, anydata value) returns json|error {
    json root = check copyJson(payload);
    json target = (check matchJson(root, path))[0];
    json child = value.toJson();
    if target is json[] {
        target.push(child);
    } else if target is map<json> && child is map<json> {
        foreach [string, json] [key, item] in child.entries() {
            target[key] = item;
        }
    } else {
        log:printError("Cannot add a child: the target is not a JSON array, or not two JSON objects");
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

function readJson(anydata payload, (string|int)[] path) returns json|error {
    json[] matches = check matchJson(check copyJson(payload), path);
    return path.indexOf("*") is int ? matches : matches[0];
}

function isJsonPayload(anydata payload) returns boolean {
    return payload is map<anydata>|anydata[] && payload !is byte[];
}

function jsonToProperty(anydata payload, anydata value) returns anydata {
    return value is string && isJsonPayload(payload) ? value.toJsonString() : value;
}

function removeJson(anydata payload, (string|int)[] path) returns anydata|error {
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

function bodyFromJson(anydata payload, json value) returns anydata {
    if value is map<json>|json[] {
        return value;
    }
    log:printError("Only JSON arrays and objects can be enriched to the body");
    return payload;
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
