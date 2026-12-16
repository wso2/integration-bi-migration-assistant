# Synapse to Ballerina migration report

3 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Approximated call configuration (3)

### `<call>` — sourceTargetApi.xml

The response of the call to endpoint 'EchoEP' is stored in property 'backendResponse' as a json, xml, string or byte[] value rather than Synapse's OM/JSON message, so string conversions of it may differ.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="EchoEP"/>
                <source type="body"/>
                <target type="property">backendResponse</target>
            </call>
```

### `<call>` — sourceTargetApi.xml

The response of the call to endpoint 'EchoEP' is stored in property 'blockingResponse' as a json, xml, string or byte[] value rather than Synapse's OM/JSON message, so string conversions of it may differ.

```xml
<call blocking="true" xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="EchoEP"/>
                <source type="body"/>
                <target type="property">blockingResponse</target>
            </call>
```

### `<call>` — sourceTargetApi.xml

The response of the call to endpoint 'EchoEP' is stored in property 'inlineResponse' as a json, xml, string or byte[] value rather than Synapse's OM/JSON message, so string conversions of it may differ.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="EchoEP"/>
                <source type="inline"><order><id>2</id></order></source>
                <target type="property">inlineResponse</target>
            </call>
```
