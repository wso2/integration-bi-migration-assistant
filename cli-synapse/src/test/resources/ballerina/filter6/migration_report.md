# Synapse to Ballerina migration report

1 Synapse construct could not be automatically converted and was left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported filter condition (1)

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter source="$trp:X-Tier" regex="a++"/>
```
