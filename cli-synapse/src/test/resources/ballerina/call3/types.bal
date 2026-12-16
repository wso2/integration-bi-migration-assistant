import ballerina/http;

public type Variables record {|
    string greeting?;
    anydata backendResponse?;
    anydata blockingResponse?;
    anydata inlineResponse?;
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
