import ballerina/http;

public type Variables record {|
    string user?;
|};

public type MessageInfo record {|
    string id;
    string to;
    string correlationId;
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
    MessageInfo message?;
|};
