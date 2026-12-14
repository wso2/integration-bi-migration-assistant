# Synapse to Ballerina migration report

5 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unresolved endpoint (1)

### `<call>` — edgeCasesApi.xml

Endpoint 'MissingEP' is not defined in the project; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="MissingEP"/>
            </call>
```

## Approximated call configuration (3)

### `<call>` — edgeCasesApi.xml

Endpoint 'SearchEP' uri-template placeholder '{query.param.page}' has no value here, so it expands to an empty string; set it manually if a mediator provides it at runtime.

```xml
<call blocking="true" xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="SearchEP"/>
                <target type="property">searchResult</target>
            </call>
```

### `<call>` — edgeCasesApi.xml

The response of the call to endpoint 'SearchEP' is stored in property 'searchResult' as a json, xml, string or byte[] value rather than Synapse's OM/JSON message, so string conversions of it may differ.

```xml
<call blocking="true" xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="SearchEP"/>
                <target type="property">searchResult</target>
            </call>
```

### `<call>` — edgeCasesApi.xml

Endpoint 'AlertEP' has no method, so Synapse reuses the incoming request's method, which is not known here; GET is used.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="AlertEP"/>
                <source type="inline"><alert note="`${x}`">a`b ${y}</alert></source>
            </call>
```

## Unsupported call configuration (1)

### `<call>` — edgeCasesApi.xml

The <call> source property 'undefinedProperty' is not set by any converted <property> mediator, so this <call> is not converted; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="SearchEP"/>
                <source type="property">undefinedProperty</source>
            </call>
```
