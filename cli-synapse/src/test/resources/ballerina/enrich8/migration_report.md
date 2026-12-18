# Synapse to Ballerina migration report

1 Synapse construct could not be automatically converted and was left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Property read by enrich but never set (1)

### `<enrich>` — enrich8.xml

The property 'MESSAGE_FORMAT' is not set by any converted mediator, so it has no value in the generated code.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                    <source type="inline">{"format": "{get-property('MESSAGE_FORMAT')}", "big": 12345678901234567890}</source>
                    <target type="body"/>
                </enrich>
```
