# Synapse to Ballerina migration report

1 Synapse construct could not be automatically converted and was left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Approximated call configuration (1)

### `<call>` — sourceTargetApi.xml

The response of the call to endpoint 'EchoEP' is stored in property 'backendResponse' as a json, xml, string or byte[] value rather than Synapse's OM/JSON message, so string conversions of it may differ.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="EchoEP"/>
                <source type="body"/>
                <target type="property">backendResponse</target>
            </call>
```
