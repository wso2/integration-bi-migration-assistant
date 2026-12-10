import ballerinax/activemq.driver as _;
import ballerinax/java.jms;
import ballerina/file;
import ballerina/log;

configurable string logFileHeadersInboundPath = "/data/in";

public listener file:Listener logFileHeadersInboundListener = new (
    path = logFileHeadersInboundPath,
    recursive = false
);

// Synapse VFS inbound endpoints process each discovered file exactly once; there is no onModify equivalent.
service on logFileHeadersInboundListener {
    remote function onCreate(file:FileEvent event) returns error? {
        Context ctx = {variables: {}};
        do {
            check LogHeadersSeq(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
        }
    }
}

configurable string logJmsInboundInitialContextFactory = "org.apache.activemq.jndi.ActiveMQInitialContextFactory";
configurable string logJmsInboundProviderUrl = "tcp://localhost:61616";

public listener jms:Listener logJmsInboundListener = new jms:Listener(
    connectionConfig = {initialContextFactory: logJmsInboundInitialContextFactory, providerUrl: logJmsInboundProviderUrl},
    consumerOptions = {
        destination: {
            'type: jms:QUEUE,
            name: "TestQueue"
        }
    }
);

service "LogJmsInbound" on logJmsInboundListener {
    remote function onMessage(jms:Message message, jms:Caller caller) returns error? {
        Context ctx = {variables: {}};
        // TODO: Inbound endpoint 'LogJmsInbound' (protocol="jms") reaches a <log> that logs the message's To address, directly or via a called sequence; this protocol has no HTTP request path for it, so it is logged empty. Manual conversion required for full parity.
        // Original Synapse:
        // <inboundEndpoint name="LogJmsInbound" protocol="jms" sequence="LogJmsSeq">
        do {
            if message !is jms:TextMessage {
                fail error("Unsupported JMS message type: expected a TextMessage");
            }
            ctx.payload = message.content;
            check LogJmsSeq(ctx);
        } on fail error err {
            log:printError("Unhandled error in mediation", 'error = err);
        }
    }
}
