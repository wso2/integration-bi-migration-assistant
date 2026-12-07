import ballerina/http;

public function isAcceptable(http:Request request, string[] mediaTypes) returns boolean {
    // APIkit answers NOT_ACCEPTABLE when the Accept header allows none of the media types; a request without one accepts any
    string[]|http:HeaderNotFoundError accepts = request.getHeaders("Accept");
    if accepts is http:HeaderNotFoundError {
        return true;
    }
    boolean hasRange = false;
    foreach string accept in accepts {
        foreach string range in re `,`.split(accept) {
            string[] params = re `;`.split(range);
            string mediaRange = params[0].trim().toLowerAscii();
            if mediaRange == "" {
                continue;
            }
            hasRange = true;
            boolean refused = false;
            foreach string param in params.slice(1) {
                if re `(?i:\s*q\s*=\s*(0(\.0*)?|\.0+)\s*)`
                    .isFullMatch(param) {
                    refused = true;
                }
            }
            if mediaRange == "*" {
                mediaRange = "*/*";
            }
            string[] rangeParts = re `/`.split(mediaRange);
            if refused || rangeParts.length() != 2 {
                continue;
            }
            foreach string mediaType in mediaTypes {
                string[] typeParts = re `/`.split(mediaType);
                if typeParts.length() != 2 {
                    continue;
                }
                if rangeParts[0] == "*" || typeParts[0] == "*"
                    || rangeParts[0] == typeParts[0]
                        && (rangeParts[1] == "*" || typeParts[1] == "*"
                            || rangeParts[1] == typeParts[1]) {
                    return true;
                }
            }
        }
    }
    return !hasRange;
}

public function jsonPayload(anydata payload) returns json|error {
    // A flow may set its payload as JSON text, such as the value of a set-payload
    return payload is string ? payload.fromJsonString() : payload.toJson();
}
