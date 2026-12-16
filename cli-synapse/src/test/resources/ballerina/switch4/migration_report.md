# Synapse to Ballerina migration report

9 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported switch source (4)

### `<switch>` — api.xml

The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.

```xml
<switch source="${payload.request.symbol}"/>
```

### `<switch>` — api.xml

The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.

```xml
<switch source="json-eval($.request.symbol)"/>
```

### `<switch>` — api.xml

The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.

```xml
<switch/>
```

### `<switch>` — api.xml

The switch source has no Ballerina translation; the generated match fails at runtime until it is rewritten manually.

```xml
<switch/>
```

## Unsupported switch element (2)

### `<switch>` — api.xml

MI never executes this child of <switch>: only <case> elements and the first <default> are read; manual review required.

```xml
<property name="X-Stray" scope="transport" value="never" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<switch>` — api.xml

MI never executes this child of <switch>: only <case> elements and the first <default> are read; manual review required.

```xml
<default xmlns="http://ws.apache.org/ns/synapse">
                    <property name="X-Branch" scope="transport" value="second-default"/>
                </default>
```

## Unsupported switch case (3)

### `<switch>` — api.xml

The case regex has no Ballerina translation; the generated case fails at runtime when reached until it is rewritten manually.

```xml
<case/>
```

### `<switch>` — api.xml

The case regex has no Ballerina translation; the generated case fails at runtime when reached until it is rewritten manually.

```xml
<case regex="a`.*"/>
```

### `<switch>` — api.xml

The case regex has no Ballerina translation; the generated case fails at runtime when reached until it is rewritten manually.

```xml
<case regex="\d+(?=px)"/>
```
