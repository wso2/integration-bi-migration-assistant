import ballerina/log;
import ballerinax/activemq.driver as _;
import ballerinax/java.jms;
import ballerina/http;

configurable string orderEPUrl = "http://localhost:9000/orders";
configurable string orderEPUsername = "order\"user";
configurable string orderEPPassword = "pa\\ss\"word";

final http:Client orderEPClient = check new (orderEPUrl, {auth: {username: orderEPUsername, password: orderEPPassword}});

configurable string orders2Url = "http://localhost:9002/orders";
configurable string orders2Username = "";
configurable string orders2Password = "";

final http:Client orders2Client = check new (orders2Url, {auth: {username: orders2Username, password: orders2Password}});

configurable string ordersInitialContextFactory = "org.apache.activemq.jndi.ActiveMQInitialContextFactory";
configurable string ordersProviderUrl = "tcp://localhost:61616";
configurable string ordersUsername = "admin";
configurable string ordersPassword = "admin";

public listener jms:Listener ordersListener = new jms:Listener(
    connectionConfig = {initialContextFactory: ordersInitialContextFactory, providerUrl: ordersProviderUrl, username: ordersUsername, password: ordersPassword},
    consumerOptions = {
        destination: {
            'type: jms:QUEUE,
            name: "OrderQueue"
        }
    }
);

service "Orders" on ordersListener {
    remote function onMessage(jms:Message message, jms:Caller caller) returns error? {
        Context ctx = {variables: {}};
        do {
            if message !is jms:TextMessage {
                fail error("Unsupported JMS message type: expected a TextMessage");
            }
            ctx.payload = message.content;
            check processOrder(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
        }
    }
}

configurable string resolvedParamEPUrl = "http://localhost:9003/params";
configurable string resolvedParamEPTokenUrl = "http://localhost:9003/token";
configurable string resolvedParamEPClientId = "id";
configurable string resolvedParamEPClientSecret = "";

final http:Client resolvedParamEPClient = check new (resolvedParamEPUrl, {auth: {tokenUrl: resolvedParamEPTokenUrl, clientId: resolvedParamEPClientId, clientSecret: resolvedParamEPClientSecret, optionalParams: {"sc\"ope": "a\\b"}}});

configurable string orderEP2Url = "http://localhost:9001/orders";

final http:Client orderEP2Client = check new (orderEP2Url);
