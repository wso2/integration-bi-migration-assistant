import ballerina/http;

public type Variables record {|
    string ERROR_MESSAGE?;
    anydata searchResult?;
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
    string restUrlPostfix = "";
|};
