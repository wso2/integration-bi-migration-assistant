import ballerina/http;

public type Variables record {|
    string vendor?;
    int amount?;
    string saved?;
    anydata copy = ();
    anydata 'key = ();
    anydata Cars = ();
    anydata Bus = ();
|};

public type Context record {|
    Variables variables;
    anydata payload = ();
    map<string> headers = {};
    map<anydata> axis2 = {};
    int statusCode?;
    http:Caller caller?;
|};
