import ballerina/http;

public type Variables record {|
    string module?;
    anydata orderId = ();
    anydata names = ();
    anydata tmp = ();
    anydata list = ();
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
|};
