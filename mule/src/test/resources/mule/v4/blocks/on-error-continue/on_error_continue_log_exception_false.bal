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

        // set payload
        string payload1 = "Error handled without logging";
        ctx.payload = payload1;
    }
}
