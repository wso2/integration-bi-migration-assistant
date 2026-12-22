# Synapse to Ballerina migration report

3 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported enrich (1)

### `<enrich>` — enrich9.xml

MI does not accept the 'remove' action with the source type 'custom' and the target type 'variable'.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                    <source xpath="json-eval($.a)"/>
                    <target action="remove" property="list" type="variable"/>
                </enrich>
```

## Property read by enrich but never set (2)

### `<enrich>` — enrich9.xml

The property 'cart' is not set by any converted mediator, so it has no value in the generated code.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
            <source xpath="json-eval($.a)"/>
            <target action="remove" property="cart" type="property"/>
        </enrich>
```

### `<enrich>` — enrich9.xml

The property 'basket' is not set by any converted mediator, so it has no value in the generated code.

```xml
<enrich xmlns="http://ws.apache.org/ns/synapse">
                    <source property="list" type="property"/>
                    <target action="child" property="basket" type="property"/>
                </enrich>
```
