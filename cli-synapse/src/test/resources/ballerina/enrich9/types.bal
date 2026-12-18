import ballerina/http;

public type Variables record {|
    string copy?;
    anydata list = ();
    anydata cart = ();
    anydata basket = ();
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
|};
