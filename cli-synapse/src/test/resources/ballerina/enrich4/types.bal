import ballerina/http;

public type Variables record {|
    anydata items = ();
    anydata name = ();
    anydata whole = ();
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
|};
