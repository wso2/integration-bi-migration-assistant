import ballerina/http;
import ballerina/log;

public listener http:Listener httpListener = new (8080);

service /filter3 on httpListener {
    resource function get seq(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            if convertToString(ctx.headers["X-Go"]) == "yes" {
                check filterThenSeq(ctx);
            } else {

                // TODO: Unresolved Synapse sequence reference 'missingSeq' (from api.xml). Referenced sequence 'missingSeq' was not found among the converted artifacts; manual conversion required.
                // Original Synapse:
                // <sequence key="missingSeq"/>

                fail error("Unresolved sequence reference: 'missingSeq'");
            }
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get respondOne(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            if convertToString(ctx.headers["X-Stop"]) == "yes" {
                ctx.payload = {"stopped": true};
                check respond(ctx);
                return;
            }
            ctx.payload = {"stopped": false};
            check respond(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }

    resource function get respondBoth(http:Caller caller) returns error? {
        Context ctx = {variables: {}, caller: caller};
        do {
            if convertToString(ctx.headers["X-Stop"]) == "yes" {
                ctx.payload = {"branch": "then"};
                check respond(ctx);
            } else {
                ctx.payload = {"branch": "else"};
                check respond(ctx);
            }
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
            ctx.payload = {"error": err.message()};
            ctx.statusCode = 500;
            check respond(ctx);
        }
    }
}
