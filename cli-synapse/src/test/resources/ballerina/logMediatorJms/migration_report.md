# Synapse to Ballerina migration report

10 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported mediator (2)

### `<drop>` — LogHeadersSeq.xml

Mediator not supported; manual conversion required.

```xml
<drop xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<drop>` — LogJmsSeq.xml

Mediator not supported; manual conversion required.

```xml
<drop xmlns="http://ws.apache.org/ns/synapse"/>
```

## Unsupported inbound endpoint parameter (7)

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'interval' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="interval">1000</parameter>
```

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'sequential' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="sequential">true</parameter>
```

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'coordination' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="coordination">true</parameter>
```

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'transport.jms.ConnectionFactoryJNDIName' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="transport.jms.ConnectionFactoryJNDIName">QueueConnectionFactory</parameter>
```

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'transport.jms.SessionTransacted' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="transport.jms.SessionTransacted">false</parameter>
```

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'transport.jms.SessionAcknowledgement' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="transport.jms.SessionAcknowledgement">AUTO_ACKNOWLEDGE</parameter>
```

### `<parameter>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' parameter 'transport.jms.ContentType' is not mapped to any Ballerina construct; manual conversion required.

```xml
<parameter name="transport.jms.ContentType">application/json</parameter>
```

## Partially supported log level (1)

### `<log>` — inboundEndpoint.xml

Inbound endpoint 'LogJmsInbound' (protocol="jms") reaches a <log> that logs the message's To address, directly or via a called sequence; this protocol has no HTTP request path for it, so it is logged empty. Manual conversion required for full parity.

```xml
<inboundEndpoint xmlns="http://ws.apache.org/ns/synapse" name="LogJmsInbound" protocol="jms" sequence="LogJmsSeq" suspend="false">
    <parameters>
        <!-- Polling interval in milliseconds -->
        <parameter name="interval">1000</parameter>
        <parameter name="sequential">true</parameter>
        <parameter name="coordination">true</parameter>

        <!-- JNDI settings — update to match your JMS provider (e.g. ActiveMQ) -->
        <parameter name="java.naming.factory.initial">org.apache.activemq.jndi.ActiveMQInitialContextFactory</parameter>
        <parameter name="java.naming.provider.url">tcp://localhost:61616</parameter>

        <!-- Connection factory and destination -->
        <parameter name="transport.jms.ConnectionFactoryJNDIName">QueueConnectionFactory</parameter>
        <parameter name="transport.jms.ConnectionFactoryType">queue</parameter>
        <parameter name="transport.jms.Destination">TestQueue</parameter>

        <!-- Session settings -->
        <parameter name="transport.jms.SessionTransacted">false</parameter>
        <parameter name="transport.jms.SessionAcknowledgement">AUTO_ACKNOWLEDGE</parameter>

        <!-- Content type of incoming JMS messages -->
        <parameter name="transport.jms.ContentType">application/json</parameter>
    </parameters>
</inboundEndpoint>
```
