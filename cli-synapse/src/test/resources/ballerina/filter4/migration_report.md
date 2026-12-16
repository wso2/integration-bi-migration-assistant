# Synapse to Ballerina migration report

11 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported filter condition (8)

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter xpath="${payload.age > 18}"/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter xpath="json-eval($.active)"/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter xpath="$trp:X-Count > 5"/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter xpath="  "/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter xpath="$trp:A|$trp:B = 'x'"/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter source="$trp:X-Type" regex="a`b"/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter source="$trp:X-Type" regex="a${b}"/>
```

### `<filter>` — api.xml

The filter condition has no Ballerina translation; the generated condition fails at runtime until it is rewritten manually.

```xml
<filter source="$trp:X-Type"/>
```

## Unsupported filter element (3)

### `<filter>` — api.xml

MI never executes this child of <filter>: mediators next to a <then> or inside a <then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at deploy time; manual review required.

```xml
<property name="X-Dropped" scope="transport" value="yes" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<filter>` — api.xml

MI never executes this child of <filter>: mediators next to a <then> or inside a <then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at deploy time; manual review required.

```xml
<property name="X-Ignored" scope="transport" value="yes" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<filter>` — api.xml

MI never executes this child of <filter>: mediators next to a <then> or inside a <then>/<else> with a sequence key are ignored, and an <else> without a <then> is rejected at deploy time; manual review required.

```xml
<else xmlns="http://ws.apache.org/ns/synapse">
                    <property name="X-Else" scope="transport" value="yes"/>
                </else>
```
