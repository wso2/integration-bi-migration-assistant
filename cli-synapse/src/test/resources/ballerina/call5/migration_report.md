# Synapse to Ballerina migration report

10 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported artifact (1)

### `<endpoint>` — LegacyAddressEP.xml

Top-level '<endpoint>' artifact is not supported; manual conversion required.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="LegacyAddressEP">
    <address uri="http://localhost:9000/legacy"/>
</endpoint>
```

## Unsupported call configuration (8)

### `<call>` — unsupportedCallsApi.xml

A <call> with an inline <endpoint> is not converted; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint>
                    <http method="get" uri-template="http://localhost:9000/inline"/>
                </endpoint>
            </call>
```

### `<call>` — unsupportedCallsApi.xml

A <call> with an <endpoint key-expression> resolved per message is not converted; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key-expression="get-property('epKey')"/>
            </call>
```

### `<call>` — unsupportedCallsApi.xml

A <call> with no <endpoint> is not converted; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<call>` — unsupportedCallsApi.xml

Endpoint 'LegacyAddressEP' was not converted to an http:Client (see its own report entry), so this <call> is not converted; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="LegacyAddressEP"/>
            </call>
```

### `<call>` — unsupportedCallsApi.xml

Endpoint 'OperatorEP' uri-template placeholder '{+uri.var.path}' uses an RFC 6570 operator or modifier, so this <call> is not converted; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="OperatorEP"/>
            </call>
```

### `<call>` — unsupportedCallsApi.xml

A <call> source of type 'custom' is not supported (only body, property and inline); manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="StockEP"/>
                <source type="custom">//order</source>
            </call>
```

### `<call>` — unsupportedCallsApi.xml

A <call> target of type 'variable' is not supported (only body and property); manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="StockEP"/>
                <target type="variable">stock</target>
            </call>
```

### `<call>` — unsupportedCallsApi.xml

The <call> attribute axis2xml="/opt/conf/axis2_client.xml" configures a custom Axis2 client, which has no http:Client equivalent; it is ignored.

```xml
<call axis2xml="/opt/conf/axis2_client.xml" blocking="true" xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="StockEP"/>
            </call>
```

## Unresolved endpoint (1)

### `<call>` — unsupportedCallsApi.xml

Endpoint 'MissingEP' is not defined in the project; manual conversion required.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
                <endpoint key="MissingEP"/>
            </call>
```
