import ballerina/http;
import ballerina/log;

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

function firstXml(xml root, string[] path) returns [xml:Element?, xml:Element]|error {
    [xml:Element?, xml:Element][] matches = matchXml(root, path);
    return matches.length() == 0 ? error("Invalid Target object to be enriched") : matches[0];
}

function replaceChild(xml:Element parent, xml:Element child, xml replacement) returns () {
    xml children = xml:concat();
    foreach xml item in parent.getChildren() {
        children += item === child ? replacement : item;
    }
    parent.setChildren(children);
}

function isEmptySource(anydata value) returns boolean {
    boolean isEmpty = value is () || (value is xml && value.length() == 0);
    if isEmpty {
        log:printError("Cannot enrich the message from an empty source");
    }
    return isEmpty;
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

function setXml(anydata payload, string[] path, anydata value) returns xml|error {
    xml root = check copyXml(payload);
    if isEmptySource(value) {
        return root;
    }
    [xml:Element?, xml:Element] [parent, element] = check firstXml(root, path);
    if value !is xml {
        setText(element, value.toString());
    } else if parent is () {
        return value;
    } else {
        replaceChild(parent, element, value);
    }
    return root;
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

function setXmlAttribute(anydata payload, string[] path, string name, anydata value) returns xml|error {
    xml root = check copyXml(payload);
    if isEmptySource(value) {
        return root;
    }
    foreach [xml:Element?, xml:Element] [_, element] in matchXml(root, path) {
        map<string> attributes = element.getAttributes();
        if attributes.hasKey(name) {
            attributes[name] = value.toString();
            return root;
        }
    }
    return error("Invalid Target object to be enriched");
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

function addXmlSibling(anydata payload, string[] path, anydata value) returns xml|error {
    xml root = check copyXml(payload);
    if isEmptySource(value) {
        return root;
    }
    [xml:Element?, xml:Element] [parent, element] = check firstXml(root, path);
    if parent is () {
        return error("The root element cannot have a sibling");
    }
    if value is xml {
        replaceChild(parent, element, element + value);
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

function selectXmlText(anydata payload, string[] path, boolean joined) returns string?|error {
    string? result = ();
    foreach xml:Element element in (check selectXml(payload, path)).elements() {
        string text = directText(element);
        if text != "" {
            result = joined ? (result ?: "") + text : text;
        }
    }
    return result;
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
