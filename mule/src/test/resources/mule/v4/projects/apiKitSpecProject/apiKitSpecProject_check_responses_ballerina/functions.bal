import ballerina/http;

public function matchesSpecPath(string[] path, string[] template) returns boolean {
    // A "*" segment of the template is a path parameter of the API spec, which matches any segment
    if path.length() != template.length() {
        return false;
    }
    foreach int i in 0 ..< path.length() {
        if template[i] != "*" && template[i] != path[i] {
            return false;
        }
    }
    return true;
}

public function isSupportedMediaType(http:Request request, string[] mediaTypes) returns boolean {
    // APIkit compares the media type of the body, without its parameters, with those the API spec declares; a request without a Content-Type is left to the resource, as its body may be optional
    string contentType = request.getContentType();
    if contentType == "" {
        return true;
    }
    return mediaTypes.indexOf(re `;`.split(contentType)[0].trim().toLowerAscii()) !is ();
}

public function jsonPayload(anydata payload) returns json|error {
    // A flow may set its payload as JSON text, such as the value of a set-payload
    return payload is string ? payload.fromJsonString() : payload.toJson();
}
