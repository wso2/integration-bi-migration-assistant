import ballerina/http;
import ballerina/log;
import ballerinax/java.jms;

jms:ConnectionConfiguration mq_configConfig = {initialContextFactory: "org.apache.activemq.jndi.ActiveMQInitialContextFactory", providerUrl: JMS_PROVIDER_URL};
public listener http:Listener http_config = new (8081);
public listener jms:Listener mq_config = new jms:Listener(
    connectionConfig = mq_configConfig,
    consumerOptions = {
        destination: {
            'type: jms:QUEUE,
            name: "QUEUE.INVENTORY.INBOUND"
        }
    }
);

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

// TODO: placeholder jms listener for mq_config
service "mq_config" on mq_config {
    function init() returns error? {
    }

    remote function onMessage(jms:Message message, jms:Caller caller) returns error? {
        Context ctx = {attributes: {jmsMessage: message}};
        log:printInfo("inventory update received");
    }
}
