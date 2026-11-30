import ballerina/http;

public type Vars record {|
    json _dwOutput_?;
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

public listener http:Listener listener_config = new (8081);

service /mule4 on listener_config {
    function init() returns error? {
    }

    resource function get orders(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}};
        json _dwOutput_ = check transformMessage(ctx);
        ctx.vars._dwOutput_ = _dwOutput_;
        ctx.payload = _dwOutput_;

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }
}

public function transformMessage(Context ctx) returns json|error => {
    "count": check int:fromString(check (<http:Request>ctx.attributes.request).getHeader("count")),
    "orderLabel": "Order " + check (<http:Request>ctx.attributes.request).getHeader("order-id"),
    "groupedLabel": "Order " + check (<http:Request>ctx.attributes.request).getHeader("order-id"),
    "region": (let string? _var_0 = check ((<http:Request>ctx.attributes.request).hasHeader("region") ? (<http:Request>ctx.attributes.request).getHeader("region") : ()) in _var_0 is () ? () : _var_0.toUpperAscii()),
    "channel": (let string? _var_1 = check ((<http:Request>ctx.attributes.request).hasHeader("channel") ? (<http:Request>ctx.attributes.request).getHeader("channel") : ()) in _var_1 is () ? () : _var_1.toLowerAscii()),
    "regionLabel": (check (<http:Request>ctx.attributes.request).getHeader("region")).toUpperAscii() + "-x",
    "nestedRegion": (let string? _var_2 = check ((<http:Request>ctx.attributes.request).hasHeader("region") ? (<http:Request>ctx.attributes.request).getHeader("region") : ()) in _var_2 is () ? () : _var_2.toLowerAscii().toUpperAscii()),
    "nestedRegionLabel": (check (<http:Request>ctx.attributes.request).getHeader("region")).toLowerAscii().toUpperAscii() + "-x",
    "nameText": (check (<http:Request>ctx.attributes.request).getHeader("name")).toString(),
    "page": (let string? _var_3 = check ((<http:Request>ctx.attributes.request).hasHeader("page") ? (<http:Request>ctx.attributes.request).getHeader("page") : ()) in _var_3 is () ? () : check int:fromString(_var_3)) ?: 1,
    "name": (let string? _var_4 = check ((<http:Request>ctx.attributes.request).hasHeader("name") ? (<http:Request>ctx.attributes.request).getHeader("name") : ()) in _var_4 is () ? () : _var_4.toString()) ?: "x",
    "token": check ((<http:Request>ctx.attributes.request).hasHeader("token") ? (<http:Request>ctx.attributes.request).getHeader("token") : ())
};
