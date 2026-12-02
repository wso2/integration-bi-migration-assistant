import ballerina/http;

public type APIKIT__NOT_FOUND distinct error;

public type APIKIT__METHOD_NOT_ALLOWED distinct error;

public type APIKIT__NOT_IMPLEMENTED distinct error;

public type Attributes record {|
    http:Request request?;
    http:Response response?;
    map<string> uriParams = {};
|};

public type Context record {|
    anydata payload = ();
    Attributes attributes;
|};
