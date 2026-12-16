import ballerina/log;
import ballerinax/activemq.driver as _;
import ballerinax/java.jms;
import ballerina/http;

configurable string orders2Url = "http://localhost:9000/orders";
configurable string orders2TokenUrl = "http://localhost:9000/token";
configurable string orders2ClientId = "id";
configurable string orders2ClientSecret = "secret";

final http:Client orders2Client = check new (orders2Url, {auth: {tokenUrl: orders2TokenUrl, clientId: orders2ClientId, clientSecret: orders2ClientSecret, optionalParams: {"scope": "read\nwrite\tall"}}});

configurable string ordersTokenUrl = "http://localhost:9001/tokens";

final http:Client ordersTokenClient = check new (ordersTokenUrl);

configurable string stockInitialContextFactory = "org.apache.activemq.jndi.ActiveMQInitialContextFactory";
configurable string stockProviderUrl = "tcp://localhost:61616";

public listener jms:Listener stockListener = new jms:Listener(
    connectionConfig = {initialContextFactory: stockInitialContextFactory, providerUrl: stockProviderUrl},
    consumerOptions = {
        destination: {
            'type: jms:QUEUE,
            name: "StockQueue"
        }
    }
);

service "Stock" on stockListener {
    remote function onMessage(jms:Message message, jms:Caller caller) returns error? {
        Context ctx = {variables: {}};
        do {
            if message !is jms:TextMessage {
                fail error("Unsupported JMS message type: expected a TextMessage");
            }
            ctx.payload = message.content;
            check ordersClient(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
        }
    }
}

configurable string stockProvider2Url = "http://localhost:9002/stock";

final http:Client stockProvider2Client = check new (stockProvider2Url);
