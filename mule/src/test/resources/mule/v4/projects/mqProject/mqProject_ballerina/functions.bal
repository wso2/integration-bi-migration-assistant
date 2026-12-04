import ballerinax/java.jms;

public function ordersInboundFlow(Context ctx) returns error? {
    // TODO: flow 'ordersInboundFlow' has initialState="stopped", so no listener is created for queue 'QUEUE.ORDER.INBOUND'. To start it, add a jms:Listener service whose onMessage builds a Context with attributes.jmsMessage and calls this function.
    jms:Connection connection0 = check new (mq_configConfig);
    jms:Session session0 = check connection0->createSession();
    jms:MessageProducer producer0 = check session0.createProducer({'type: jms:QUEUE, name: "QUEUE.ORDER.UPSERT"});
}
