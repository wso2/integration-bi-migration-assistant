import ballerina/http;

public function isAcceptable(http:Request request, string[] mediaTypes) returns boolean {
    // APIkit answers NOT_ACCEPTABLE when no Accept range is compatible with a media type, ignoring quality values; a request without one accepts any
    string[]|http:HeaderNotFoundError accepts = request.getHeaders("Accept");
    if accepts is http:HeaderNotFoundError {
        return true;
    }
    boolean hasRange = false;
    foreach string accept in accepts {
        foreach string range in re `,`.split(accept) {
            string mediaRange = re `;`.split(range)[0].trim().toLowerAscii();
            if mediaRange == "" {
                continue;
            }
            hasRange = true;
            string[] rangeParts = re `/`.split(mediaRange);
            string rangeType = rangeParts[0].trim();
            string rangeSubtype = rangeParts.length() > 1
                ? rangeParts[1].trim() : "*";
            foreach string mediaType in mediaTypes {
                string[] typeParts = re `/`.split(mediaType);
                if typeParts.length() == 2
                    && (rangeType == typeParts[0] || rangeType == "*"
                        || typeParts[0] == "*")
                    && (rangeSubtype == typeParts[1] || rangeSubtype == "*"
                        || typeParts[1] == "*") {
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
