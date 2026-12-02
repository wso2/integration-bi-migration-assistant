import ballerina/log;

public function get\:\\orders\\\(id\)\\notes\:orders\-config(Context ctx) {
    log:printInfo(string `Listing notes of ${ctx.attributes.uriParams.get("id").toString()}`);
}

public function delete\:\\orders\\\(orderId\)\:orders\-config(Context ctx) {
    log:printInfo(string `Deleting order ${ctx.attributes.uriParams.get("orderId").toString()}`);
}

public function jsonPayload(anydata payload) returns json|error {
    // A flow may set its payload as JSON text, such as the value of a set-payload
    return payload is string ? payload.fromJsonString() : payload.toJson();
}
