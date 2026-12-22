# Synapse to Ballerina migration report

16 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported enrich (16)

### `<enrich>` — enrich7.xml

The path '$..name' is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source xpath="json-eval($..name)"/>
                <target property="a" type="property"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

The path '//a[1]/b' is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source xpath="//a[1]/b"/>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

The path '//x:a' is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source xpath="//x:a"/>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

MI ignores an attribute used as the source.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source xpath="//a/@id"/>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

Adding a child through a wildcard path is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": 1}</source>
                <target action="child" xpath="json-eval($.a[*])"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

An inline source read from a local entry or registry key is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source key="gov:config.json" type="inline"/>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

The inline source is not strict JSON, or uses an expression or a number that is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{unquoted: 1}</source>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

The inline source is not strict JSON, or uses an expression or a number that is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": {//b}}</source>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

Expressions inside inline XML are not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline"><a xmlns="">{$ctx:b}</a></source>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

JSON or an expression cannot be put into an XML target.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": 1}</source>
                <target xpath="//a"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

MI does not accept the source type 'body' with the target type 'body'.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="body"/>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

MI does not accept the source type 'envelope' with the target type 'body'.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="envelope"/>
                <target type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

MI does not accept the 'remove' action with the source type 'inline' and the target type 'body'.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": 1}</source>
                <target action="remove" type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

A body target only supports the 'replace' action, or 'child' with an XML source.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": 1}</source>
                <target action="sibling" type="body"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

MI does not support the 'sibling' action on JSON; use 'child'.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": 1}</source>
                <target action="sibling" xpath="json-eval($.b)"/>
            </enrich>
```

### `<enrich>` — enrich7.xml

The 'variable' target is not supported.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                <source type="inline">{"a": 1}</source>
                <target type="variable" variable="v"/>
            </enrich>
```
