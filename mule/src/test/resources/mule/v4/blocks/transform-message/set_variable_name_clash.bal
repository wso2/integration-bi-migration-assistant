import ballerina/http;
import ballerina/log;

public type Vars record {|
    any id?;
    json order\-ref?;
|};

public type Attributes record {|
    http:Request request?;
    http:Response response?;
    map<string> uriParams = {};
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
    Attributes attributes;
|};

public listener http:Listener config = new (8081);

service /mule4 on config {
    function init() returns error? {
    }

    resource function get orders/[string id](http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new, uriParams: {id}}};
        ctx.vars.id = check setLogVariables(ctx);
        ctx.vars.order\-ref = check setLogVariables1(ctx);
        log:printInfo(string `Order id: ${ctx.vars?.id.toString()}`);

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }
}

public function setLogVariables(Context ctx) returns any|error => check (ctx.attributes.uriParams.hasKey("id") ? ctx.attributes.uriParams.get("id") : error("no such uri param"));

public function setLogVariables1(Context ctx) returns json|error => {"id": check (ctx.attributes.uriParams.hasKey("id") ? ctx.attributes.uriParams.get("id") : error("no such uri param"))};
