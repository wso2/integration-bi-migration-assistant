import ballerina/http;

public type Variables record {|
    anydata originalBody = ();
    string plain?;
    json asJson = ();
    anydata copied = ();
    anydata status = ();
    anydata count = ();
    anydata saved\-note = ();
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
|};
