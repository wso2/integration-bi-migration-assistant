import ballerina/http;

configurable string resilientEPUrl = "http://localhost:9000/resilient";

final http:Client resilientEPClient = check new (resilientEPUrl);

configurable string noActionEPUrl = "http://localhost:9000/no-action";

final http:Client noActionEPClient = check new (noActionEPUrl);

configurable string neverEPUrl = "http://localhost:9000/never";

final http:Client neverEPClient = check new (neverEPUrl);

configurable string dynamicCredsEPUrl = "http://localhost:9000/dynamic-creds";

final http:Client dynamicCredsEPClient = check new (dynamicCredsEPUrl);
