import ballerina/data.xmldata;
import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /switch2 on httpListener {
    resource function post route(http:Caller caller, http:Request request) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            check emitPayload(ctx, request);
            match convertToString((ctx.payload is () ? "" : xpathStringOrEmpty(xmldata:transform(check convertToXml(ctx.payload), `//order/type`, string)))) {
                "express" => {
                    ctx.payload = {"route": "express"};
                    check respond(ctx);
                    return;
                }
                var switchValue if re `std.*`.isFullMatch(switchValue) => {
                    ctx.headers["X-Route"] = "standard";
                    match convertToOptionalString(ctx.headers["X-Region"]) {
                        "eu"|"us" => {
                            ctx.headers["X-Region-Route"] = "known";
                        }
                        var switchValue1 if switchValue1 is string && re `(?i:apac.*)`.isFullMatch(switchValue1) => {
                            ctx.headers["X-Region-Route"] = "apac";
                        }
                    }
                }
                _ => {
                    if re `yes`.isFullMatch(convertToString(ctx.headers["X-Fallback"])) {
                        ctx.headers["X-Route"] = "fallback";
                    }
                }
            }
            match convertToOptionalString(ctx.headers["X-Priority"]) {
                "high" => {
                    ctx.headers["X-Priority-Route"] = "urgent";
                }
                _ => {
                    ctx.headers["X-Priority-Route"] = "normal";
                }
            }
            ctx.payload = {"ok": true};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get all(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            match convertToOptionalString(ctx.headers["X-Answer"]) {
                "yes" => {
                    ctx.payload = {"answer": "yes"};
                    check respond(ctx);
                }
                _ => {
                    ctx.payload = {"answer": "no"};
                    check respond(ctx);
                }
            }
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
