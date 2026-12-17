/*
 *  Copyright (c) 2026, WSO2 LLC. (http://www.wso2.com).
 *
 *  WSO2 LLC. licenses this file to you under the Apache License,
 *  Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package synapse.converter.bir.mediators.enrich;

import common.BallerinaModel.Function;
import common.BallerinaModel.Import;
import common.BallerinaModel.Parameter;
import common.BallerinaModel.Statement;
import common.BallerinaModel.TypeDesc.BallerinaType;
import org.jetbrains.annotations.NotNull;
import synapse.converter.ConversionContext;

import java.util.List;

/**
 * The Ballerina helper functions an enrich conversion calls. Each is generated only when used. They edit a copy of
 * the payload, so a property holding an earlier payload keeps its content. They log where MI logs and carries on, and
 * return an error where MI faults.
 */
enum EnrichFunction {

    // Once a wildcard is passed, branches without a match are skipped instead of failing.
    MATCH_JSON("matchJson", List.of("json root", "(string|int)[] path"), "json[]|error", false, List.of(),
            "json[] matches = [root];",
            "boolean anyMatch = false;",
            """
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
                    }""",
            "return matches;"),

    COPY_JSON("copyJson", List.of("anydata payload"), "json|error", false, List.of(),
            "if payload is xml { return error(\"The enrich JSON path needs a JSON payload\"); }",
            "return payload.toJson();"),

    READ_JSON("readJson", List.of("anydata payload", "(string|int)[] path"), "json|error", false,
            List.of(COPY_JSON, MATCH_JSON),
            "json[] matches = check matchJson(check copyJson(payload), path);",
            "return path.indexOf(\"*\") is int ? matches : matches[0];"),

    SET_JSON("setJson", List.of("anydata payload", "(string|int)[] path", "anydata value"), "json|error", false,
            List.of(COPY_JSON, MATCH_JSON),
            "json root = check copyJson(payload);",
            "string|int last = path[path.length() - 1];",
            "boolean updated = false;",
            """
                    foreach json parent in check matchJson(root, path.slice(0, path.length() - 1)) {
                        if parent is map<json> && last is string && parent.hasKey(last) {
                            parent[last] = value.toJson();
                            updated = true;
                        } else if parent is json[] && last is int && last < parent.length() {
                            parent[last] = value.toJson();
                            updated = true;
                        }
                    }""",
            "if !updated { return error(string `No results for JSON path step '${last}'`); }",
            "return root;"),

    ADD_JSON_CHILD("addJsonChild", List.of("anydata payload", "(string|int)[] path", "anydata value"), "json|error",
            true,
            List.of(COPY_JSON, MATCH_JSON),
            "json root = check copyJson(payload);",
            "json target = (check matchJson(root, path))[0];",
            "json child = value.toJson();",
            """
                    if target is json[] {
                        target.push(child);
                    } else if target is map<json> && child is map<json> {
                        foreach [string, json] [key, item] in child.entries() {
                            target[key] = item;
                        }
                    } else {
                        log:printError("Cannot add a child: the target is not a JSON array, or not two JSON objects");
                    }""",
            "return root;"),

    REMOVE_JSON("removeJson", List.of("anydata payload", "(string|int)[] path"), "anydata|error", false,
            List.of(COPY_JSON, MATCH_JSON),
            "json root = check copyJson(payload);",
            "string|int last = path[path.length() - 1];",
            "boolean removed = false;",
            """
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
                    }""",
            """
                    if !removed && path.indexOf("*") is () {
                        return error(string `No results for JSON path step '${last}'`);
                    }""",
            "return root;"),

    RENAME_JSON_KEY("renameJsonKey", List.of("anydata payload", "(string|int)[] path", "string key",
            "anydata newKey"), "json|error",
            false, List.of(COPY_JSON, MATCH_JSON),
            "if newKey !is string|int|float|decimal|boolean { return error(\"The new key name must be a string\"); }",
            "json root = check copyJson(payload);",
            """
                    foreach json parent in check matchJson(root, path) {
                        if parent !is map<json> || !parent.hasKey(key) {
                            return error(string `No JSON key '${key}' to rename`);
                        }
                        json value = parent.remove(key);
                        parent[newKey.toString()] = value;
                    }""",
            "return root;"),

    IS_JSON_PAYLOAD("isJsonPayload", List.of("anydata payload"), "boolean", false, List.of(),
            "return payload is map<anydata>|anydata[] && payload !is byte[];"),

    // With a JSON payload, MI keeps JSON in a property as text, so a string keeps its quotes.
    JSON_TO_PROPERTY("jsonToProperty", List.of("anydata payload", "anydata value"), "anydata", false,
            List.of(IS_JSON_PAYLOAD),
            "return value is string && isJsonPayload(payload) ? value.toJsonString() : value;"),

    PARSE_PROPERTY("parseProperty", List.of("anydata value"), "anydata|error", false, List.of(),
            "if value is () { return error(\"Failed to get the source for enriching: the property is not set\"); }",
            """
                    if value is string {
                        json|error parsed = value.fromJsonString();
                        return parsed is error ? value : parsed;
                    }""",
            "return value;"),

    COPY_PROPERTY("copyProperty", List.of("anydata payload", "anydata value"), "anydata|error", false,
            List.of(IS_JSON_PAYLOAD, JSON_TO_PROPERTY, PARSE_PROPERTY),
            "if value is xml || !isJsonPayload(payload) { return value; }",
            "return jsonToProperty(payload, check parseProperty(value));"),

    // MI reads the value as JSON again, and uses an empty string when the path has no result.
    INLINE_JSON_VALUE("inlineJsonValue", List.of("anydata payload", "(string|int)[] path"), "anydata|error", false,
            List.of(READ_JSON, PARSE_PROPERTY),
            "if payload is xml { return error(\"An inline json-eval needs a JSON payload\"); }",
            "json|error value = readJson(payload, path);",
            "return value is error ? \"\" : value is () ? () : parseProperty(value);"),

    BODY_FROM_JSON("bodyFromJson", List.of("anydata payload", "json value"), "anydata", true, List.of(),
            "if value is map<json>|json[] { return value; }",
            "log:printError(\"Only JSON arrays and objects can be enriched to the body\");",
            "return payload;"),

    // MI replaces only the text of an element and keeps its child elements.
    SET_TEXT("setText", List.of("xml:Element element", "string text"), "()", false, List.of(),
            "xml children = xml:concat();",
            "foreach xml item in element.getChildren() { if item !is xml:Text { children += item; } }",
            "element.setChildren(children + xml:createText(text));"),

    BODY_FROM_PROPERTY("bodyFromProperty", List.of("anydata payload", "anydata value"), "anydata|error", false,
            List.of(BODY_FROM_JSON, PARSE_PROPERTY, SET_TEXT),
            "if value is xml { return value.length() == 0 ? payload : value; }",
            "if payload is xml && value is () { return payload; }",
            "json content = (check parseProperty(value)).toJson();",
            """
                    if payload is xml:Element && content !is map<json>|json[] {
                        xml:Element root = payload.clone();
                        setText(root, value.toString());
                        return root;
                    }""",
            "return bodyFromJson(payload, content);"),

    ADD_PROPERTY_CHILD("addPropertyChild", List.of("anydata property", "anydata value"), "anydata|error", true,
            List.of(PARSE_PROPERTY),
            """
                    if property is xml && value is xml {
                        xml copy = property.clone();
                        if copy is xml:Element {
                            copy.setChildren(copy.getChildren() + value);
                            return copy;
                        }
                    }""",
            "json target = property is () ? () : (check parseProperty(property)).toJson();",
            """
                    if target is json[] {
                        target.push((check parseProperty(value)).toJson());
                        return target;
                    }""",
            "log:printError(\"Cannot add a child: the property is not a JSON array or an XML element\");",
            "return property;"),

    COLLECT_XML("collectXml", List.of("xml:Element? parent", "xml:Element element",
            "string[] path", "boolean anyDepth", "[xml:Element?, xml:Element][] matches"), "()", false, List.of(),
            """
                    if path[0] == "*" || element.getName() == path[0] {
                        if path.length() == 1 {
                            matches.push([parent, element]);
                        } else {
                            foreach xml:Element child in element.elementChildren() {
                                collectXml(element, child, path.slice(1), false, matches);
                            }
                        }
                    }""",
            """
                    if anyDepth {
                        foreach xml:Element child in element.elementChildren() {
                            collectXml(element, child, path, true, matches);
                        }
                    }"""),

    // Pairs each match with its parent, which a replacement has to go through.
    MATCH_XML("matchXml", List.of("xml root", "string[] path"), "[xml:Element?, xml:Element][]", false,
            List.of(COLLECT_XML),
            "[xml:Element?, xml:Element][] matches = [];",
            "boolean anyDepth = path[0].startsWith(\"//\");",
            "string[] steps = anyDepth ? [path[0].substring(2), ...path.slice(1)] : path;",
            "foreach xml:Element element in root.elements() { collectXml((), element, steps, anyDepth, matches); }",
            "return matches;"),

    COPY_XML("copyXml", List.of("anydata payload"), "xml|error", false, List.of(),
            "if payload is xml { return payload.clone(); }",
            "return error(\"The enrich XPath needs an XML payload\");"),

    SELECT_XML("selectXml", List.of("anydata payload", "string[] path"), "xml|error", false, List.of(COPY_XML,
            MATCH_XML),
            // An empty xml template has length 1, unlike xml:concat().
            "xml selected = xml:concat();",
            """
                    foreach [xml:Element?, xml:Element] [_, element] in matchXml(check copyXml(payload), path) {
                        selected += element;
                    }""",
            "return selected;"),

    DIRECT_TEXT("directText", List.of("xml:Element element"), "string", false, List.of(),
            "string text = \"\";",
            "foreach xml item in element.getChildren() { if item is xml:Text { text += item.data(); } }",
            "return text;"),

    SELECT_XML_TEXT("selectXmlText", List.of("anydata payload", "string[] path", "boolean joined"), "string?|error",
            false, List.of(SELECT_XML, DIRECT_TEXT),
            "string? result = ();",
            """
                    foreach xml:Element element in (check selectXml(payload, path)).elements() {
                        string text = directText(element);
                        if text != "" {
                            result = joined ? (result ?: "") + text : text;
                        }
                    }""",
            "return result;"),

    FIRST_XML("firstXml", List.of("xml root", "string[] path"), "[xml:Element?, xml:Element]|error", false,
            List.of(MATCH_XML),
            "[xml:Element?, xml:Element][] matches = matchXml(root, path);",
            "return matches.length() == 0 ? error(\"Invalid Target object to be enriched\") : matches[0];"),

    REPLACE_CHILD("replaceChild", List.of("xml:Element parent", "xml:Element child", "xml replacement"), "()", false,
            List.of(),
            "xml children = xml:concat();",
            "foreach xml item in parent.getChildren() { children += item === child ? replacement : item; }",
            "parent.setChildren(children);"),

    IS_EMPTY_SOURCE("isEmptySource", List.of("anydata value"), "boolean", true, List.of(),
            "boolean isEmpty = value is () || (value is xml && value.length() == 0);",
            "if isEmpty { log:printError(\"Cannot enrich the message from an empty source\"); }",
            "return isEmpty;"),

    SET_XML("setXml", List.of("anydata payload", "string[] path", "anydata value"), "xml|error", false,
            List.of(COPY_XML, FIRST_XML, REPLACE_CHILD, IS_EMPTY_SOURCE, SET_TEXT),
            "xml root = check copyXml(payload);",
            "if isEmptySource(value) { return root; }",
            "[xml:Element?, xml:Element] [parent, element] = check firstXml(root, path);",
            """
                    if value !is xml {
                        setText(element, value.toString());
                    } else if parent is () {
                        return value;
                    } else {
                        replaceChild(parent, element, value);
                    }""",
            "return root;"),

    // MI removes the matched text node and appends the new element after the remaining children.
    REPLACE_FIRST_TEXT("replaceFirstText", List.of("xml:Element element", "xml replacement"), "()", false, List.of(),
            "xml children = xml:concat();",
            "boolean removed = false;",
            """
                    foreach xml item in element.getChildren() {
                        if item is xml:Text && !removed {
                            removed = true;
                        } else {
                            children += item;
                        }
                    }""",
            "element.setChildren(children + replacement);"),

    SET_XML_TEXT("setXmlText", List.of("anydata payload", "string[] path", "anydata value"), "xml|error", false,
            List.of(COPY_XML, MATCH_XML, IS_EMPTY_SOURCE, DIRECT_TEXT, SET_TEXT, REPLACE_FIRST_TEXT),
            "xml root = check copyXml(payload);",
            "if isEmptySource(value) { return root; }",
            """
                    foreach [xml:Element?, xml:Element] [_, element] in matchXml(root, path) {
                        if directText(element) != "" {
                            if value is xml {
                                replaceFirstText(element, value.get(0));
                            } else {
                                setText(element, value.toString());
                            }
                            return root;
                        }
                    }""",
            "return error(\"Invalid Target object to be enriched\");"),

    SET_XML_ATTRIBUTE("setXmlAttribute", List.of("anydata payload", "string[] path", "string name", "anydata value"),
            "xml|error",
            false, List.of(COPY_XML, MATCH_XML, IS_EMPTY_SOURCE),
            "xml root = check copyXml(payload);",
            "if isEmptySource(value) { return root; }",
            """
                    foreach [xml:Element?, xml:Element] [_, element] in matchXml(root, path) {
                        map<string> attributes = element.getAttributes();
                        if attributes.hasKey(name) {
                            attributes[name] = value.toString();
                            return root;
                        }
                    }""",
            "return error(\"Invalid Target object to be enriched\");"),

    ADD_XML_CHILD("addXmlChild", List.of("anydata payload", "string[] path", "anydata value"), "xml|error", false,
            List.of(COPY_XML, FIRST_XML, IS_EMPTY_SOURCE),
            "xml root = check copyXml(payload);",
            "if isEmptySource(value) { return root; }",
            "[xml:Element?, xml:Element] [_, element] = check firstXml(root, path);",
            "if value is xml { element.setChildren(element.getChildren() + value); }",
            "return root;"),

    ADD_XML_SIBLING("addXmlSibling", List.of("anydata payload", "string[] path", "anydata value"), "xml|error", false,
            List.of(COPY_XML, FIRST_XML, REPLACE_CHILD, IS_EMPTY_SOURCE),
            "xml root = check copyXml(payload);",
            "if isEmptySource(value) { return root; }",
            "[xml:Element?, xml:Element] [parent, element] = check firstXml(root, path);",
            "if parent is () { return error(\"The root element cannot have a sibling\"); }",
            "if value is xml { replaceChild(parent, element, element + value); }",
            "return root;"),

    REMOVE_XML("removeXml", List.of("anydata payload", "string[] path"), "xml|error", false,
            List.of(COPY_XML, MATCH_XML, REPLACE_CHILD),
            "xml root = check copyXml(payload);",
            """
                    foreach [xml:Element?, xml:Element] [parent, element] in matchXml(root, path) {
                        if parent is () {
                            return xml:concat();
                        }
                        replaceChild(parent, element, xml ``);
                    }""",
            "return root;");

    private static final Import LOG_IMPORT = new Import("ballerina", "log");

    private final String balName;
    private final List<String> parameters;
    private final String returnType;
    private final boolean logs;
    private final List<EnrichFunction> dependencies;
    private final List<String> body;

    EnrichFunction(String balName, List<String> parameters, String returnType, boolean logs,
                   List<EnrichFunction> dependencies, String... body) {
        this.balName = balName;
        this.parameters = parameters;
        this.returnType = returnType;
        this.logs = logs;
        this.dependencies = dependencies;
        this.body = List.of(body);
    }

    @NotNull
    String call(ConversionContext context, String... arguments) {
        return nameIn(context) + "(" + String.join(", ", arguments) + ")";
    }

    @NotNull
    private String nameIn(ConversionContext context) {
        String name = balName;
        while (context.isSequenceOrStubName(name)) {
            name += "Helper";
        }
        return name;
    }

    void register(ConversionContext context) {
        dependencies.forEach(dependency -> dependency.register(context));
        if (logs) {
            context.addImports(ConversionContext.FUNCTIONS_BAL_FILE, List.of(LOG_IMPORT));
        }
        context.addConverterFunction(new Function(nameIn(context), parameterList(), new BallerinaType(returnType),
                body.stream().map(line -> (Statement) new Statement.BallerinaStatement(
                        withHelperNames(line, context))).toList()));
    }

    @NotNull
    private String withHelperNames(String line, ConversionContext context) {
        String renamed = line;
        for (EnrichFunction function : values()) {
            renamed = renamed.replaceAll("\\b" + function.balName + "\\(", function.nameIn(context) + "(");
        }
        return renamed;
    }

    @NotNull
    private List<Parameter> parameterList() {
        return parameters.stream().map(parameter -> {
            int nameStart = parameter.lastIndexOf(' ') + 1;
            return new Parameter(parameter.substring(nameStart),
                    new BallerinaType(parameter.substring(0, nameStart - 1)));
        }).toList();
    }
}
