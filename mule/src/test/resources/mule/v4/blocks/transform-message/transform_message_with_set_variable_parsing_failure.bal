import ballerina/log;

public type Vars record {|
    json multiCancel?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
|};

public function mule6demoFlow(Context ctx) {
    json multiCancel = transformMessage(ctx);
    ctx.vars.multiCancel = multiCancel;
    log:printInfo(ctx.vars?.multiCancel.toString());
}

public function transformMessage(Context ctx) returns json {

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

    panic error("DataWeave script was not migrated; manual conversion required");
}
