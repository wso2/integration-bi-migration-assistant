import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /switch1 on httpListener {
    resource function get tier(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            match convertToOptionalString(ctx.headers["X-Tier"]) {
                "gold" => {
                    ctx.headers["X-Branch"] = "gold";
                }
                "silver"|"bronze" => {
                    ctx.headers["X-Branch"] = "metal";
                }
                var switchValue if switchValue is string && re `(?i:vip)`.isFullMatch(switchValue) => {
                    ctx.headers["X-Branch"] = "vip";
                }
                var switchValue if switchValue is string && re `eu-.*`.isFullMatch(switchValue) => {
                    ctx.headers["X-Branch"] = "europe";
                }
                "platinum" => {
                    ctx.headers["X-Branch"] = "platinum";
                }
                _ => {
                    ctx.headers["X-Branch"] = "other";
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

    resource function get nodefault(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            ctx.variables.mode = convertToString(ctx.headers["X-Mode"]);
            match convertToOptionalString(ctx.variables.mode) {
                "fast" => {
                    ctx.headers["X-Branch"] = "fast";
                }
                "slow" => {
                    ctx.headers["X-Branch"] = "slow";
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

    resource function get unset(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            match convertToOptionalString(ctx.variables.neverSet) {
                var switchValue if switchValue is string && re `.*`.isFullMatch(switchValue) => {
                    ctx.headers["X-Branch"] = "any";
                }
                _ => {
                    ctx.headers["X-Branch"] = "unset";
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
}
