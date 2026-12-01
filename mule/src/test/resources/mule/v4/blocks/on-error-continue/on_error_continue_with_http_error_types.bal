import ballerina/http;
import ballerina/uuid;

public type Vars record {|
    string httpStatus?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
    string correlationId = uuid:createType4AsString();
|};

public type HTTP__CONNECTIVITY distinct error;

public type HTTP__TIMEOUT distinct error;

public type HTTP__NOT_FOUND distinct error;

public function demoFlow(Context ctx) {
    do {

        // http client request
        http:Client http_request_config = check new ("localhost:8081");
        http:Response clientResult0 = check http_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
        ctx.payload = check clientResult0.getJsonPayload();
    } on fail error err {
        // TODO: if conditions may require some manual adjustments
        if err is HTTP__CONNECTIVITY|http:ClientConnectorError|http:SslError {

            // on-error-continue

            ctx.vars.httpStatus = "503";
        } else if err is HTTP__TIMEOUT|http:IdleTimeoutError {
            // on-error-continue
            ctx.vars.httpStatus = "504";
        } else if err is HTTP__NOT_FOUND {
            // TODO: nothing in the converted code raises HTTP:NOT_FOUND; for a status error, check the http:Response status code instead
            // on-error-continue
            ctx.vars.httpStatus = "404";
        } else {
            panic err;
        }
    }
}
