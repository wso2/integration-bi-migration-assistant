# Synapse to Ballerina migration report

6 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported header (5)

### `<header>` — headerApi.xml

SOAP headers (the default scope) are not supported; manual conversion required.

```xml
<header xmlns:ns="urn:example" name="ns:Auth" value="token" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<header>` — headerApi.xml

SOAP headers (the default scope) are not supported; manual conversion required.

```xml
<header action="remove" name="Action" scope="default" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<header>` — headerApi.xml

SOAP headers (the default scope) are not supported; manual conversion required.

```xml
<header xmlns="http://ws.apache.org/ns/synapse">
                <ns:Trace xmlns:ns="urn:example">on</ns:Trace>
            </header>
```

### `<header>` — headerApi.xml

A transport header without a name is not supported; manual conversion required.

```xml
<header scope="transport" xmlns="http://ws.apache.org/ns/synapse">
                <x/>
            </header>
```

### `<header>` — headerApi.xml

A transport header without a name is not supported; manual conversion required.

```xml
<header name="" scope="transport" value="noName" xmlns="http://ws.apache.org/ns/synapse"/>
```

## Unsupported expression (1)

### `<header>` — headerApi.xml

The expression 'get-property('notDefined')' is not supported; manual conversion required.

```xml
<header expression="get-property('notDefined')" name="X-Unknown" scope="transport" xmlns="http://ws.apache.org/ns/synapse"/>
```
