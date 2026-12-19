import ballerinax/java.jms;

public type Vars record {|
    anydata sourceApi?;
|};

public type Context record {|
    anydata payload = ();
    Vars vars = {};
|};

configurable string JMS_PROVIDER_URL = ?;
jms:ConnectionConfiguration mq_configConfig = {initialContextFactory: "org.apache.activemq.jndi.ActiveMQInitialContextFactory", providerUrl: JMS_PROVIDER_URL};

public function mqPublishFlow(Context ctx) {
    anydata sourceApi = setSourceApi(ctx);
    ctx.vars.sourceApi = sourceApi;
    jms:Connection connection0 = check new (mq_configConfig);
    jms:Session session0 = check connection0->createSession();
    jms:MessageProducer producer0 = check session0.createProducer({'type: jms:QUEUE, name: "destinationQueue"});
    jms:MapMessage jmsMessage0 = {
        content: {
            "source_api": ctx.vars?.sourceApi
        }
    };
    check producer0->send(jmsMessage0);
}

public function setSourceApi(Context ctx) returns anydata => "orders-api";
