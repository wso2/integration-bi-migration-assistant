import ballerina/log;

public type Context record {|
    anydata payload = ();
|};

public function demoFlow(Context ctx) {
    do {

        // set payload
        anydata payload0 = 1 / 0;
        ctx.payload = payload0;
    } on fail error err {
        // on-error-continue
        log:printError("Message: " + err.message());
        log:printError("Trace: " + err.stackTrace().toString());

        // set payload
        string payload1 = "Error handled with default logging";
        ctx.payload = payload1;
    }
}
