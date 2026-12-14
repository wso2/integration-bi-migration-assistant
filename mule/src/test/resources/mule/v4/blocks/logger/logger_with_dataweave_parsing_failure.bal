import ballerina/log;

public type Context record {|
    anydata payload = ();
|};

public function loggerFlow(Context ctx) {
    string logMessage0 = _dwMethod(ctx);
    log:printInfo(logMessage0.toJsonString());
}

public function _dwMethod(Context ctx) returns string {

    // TODO: DATAWEAVE PARSING FAILED.
    // ------------------------------------------------------------------------
    // Error details: line 5:18 no viable alternative at input '(item)->{intentionallyadded'
    // ------------------------------------------------------------------------
    // %dw 2.0
    // output application/json
    // ---
    // payload map (item) -> {
    //     intentionally added this line to fail dw parsing
    // }
    // ------------------------------------------------------------------------

    return "TODO: DataWeave log message was not migrated";
}
