import ballerina/http;

public type Variables record {|
    string mode?;
    boolean enabled?;
    string neverSet?;
    string ERROR_MESSAGE?;
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
|};
