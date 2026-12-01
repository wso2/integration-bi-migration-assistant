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

public type HTTP__SERVICE_UNAVAILABLE distinct error;

public function demoFlow(Context ctx) {
    do {

        // http client request
        http:Client http_request_config = check new ("localhost:8081");
        http:Response clientResult0 = check http_request_config->/orders.get(headers = {"X-Correlation-ID": ctx.correlationId});
        ctx.payload = check clientResult0.getJsonPayload();
    } on fail error err {
        // TODO: if conditions may require some manual adjustments
        if err is HTTP__CONNECTIVITY|http:ClientConnectorError|http:SslError|HTTP__TIMEOUT|http:IdleTimeoutError|HTTP__SERVICE_UNAVAILABLE {

            // TODO: nothing in the converted code raises HTTP:SERVICE_UNAVAILABLE; for a status error, check the http:Response status code instead

            // on-error-continue

            ctx.vars.httpStatus = "503";
        } else {

            // on-error-continue

            ctx.vars.httpStatus = "500";
        }
    }
}
