import ballerina/log;

public function get\:\\orders\\\(id\)\\notes\:orders\-config(Context ctx) {
    log:printInfo(string `Listing notes of ${ctx.attributes.uriParams.get("id").toString()}`);
}

public function delete\:\\orders\\\(orderId\)\:orders\-config(Context ctx) {
    log:printInfo(string `Deleting order ${ctx.attributes.uriParams.get("orderId").toString()}`);
}
