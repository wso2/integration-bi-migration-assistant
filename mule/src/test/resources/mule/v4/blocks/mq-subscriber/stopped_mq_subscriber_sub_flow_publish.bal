import ballerina/http;
import ballerinax/java.jms;

public type Attributes record {|
    http:Request request?;
    http:Response response?;
    map<string> uriParams = {};
    jms:Message jmsMessage?;
|};

public type Context record {|
    anydata payload = ();
    Attributes attributes;
|};

configurable string JMS_PROVIDER_URL = "tcp://localhost:61616";
jms:ConnectionConfiguration mq_configConfig = {initialContextFactory: "org.apache.activemq.jndi.ActiveMQInitialContextFactory", providerUrl: JMS_PROVIDER_URL};
public listener http:Listener http_config = new (8081);

service / on http_config {
    function init() returns error? {
    }

    resource function default orders(http:Request request) returns http:Response|error {
        Context ctx = {attributes: {request, response: new}};

        // set payload
        string payload0 = "{\"status\": \"ok\"}";
        ctx.payload = payload0;

        (<http:Response>ctx.attributes.response).setPayload(ctx.payload);
        return <http:Response>ctx.attributes.response;
    }
}

public function ordersInboundFlow(Context ctx) returns error? {
    // TODO: flow 'ordersInboundFlow' has initialState="stopped", so no listener is created for queue 'QUEUE.ORDER.INBOUND'. To start it, add a jms:Listener service whose onMessage builds a Context with attributes.jmsMessage and calls this function.
    publishOrderSubFlow(ctx);
}

public function publishOrderSubFlow(Context ctx) {
    jms:Connection connection0 = check new (mq_configConfig);
    jms:Session session0 = check connection0->createSession();
    jms:MessageProducer producer0 = check session0.createProducer({'type: jms:QUEUE, name: "QUEUE.ORDER.UPSERT"});
}
