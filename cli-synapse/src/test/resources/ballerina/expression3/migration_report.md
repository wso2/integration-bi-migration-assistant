# Synapse to Ballerina migration report

6 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported expression (6)

### `<property>` — expr.xml

The expression '$query:q' is not supported; manual conversion required.

```xml
<property name="unsupported" scope="default" type="INTEGER" expression="$query:q"/>
```

### `<property>` — expr.xml

The expression 'concat('a', 'b')' is not supported; manual conversion required.

```xml
<property name="concatVar" scope="default" type="STRING" expression="concat('a', 'b')"/>
```

### `<property>` — expr.xml

The expression 'json-eval($.id)' is not supported; manual conversion required.

```xml
<property name="X-Id" scope="transport" type="STRING" expression="json-eval($.id)"/>
```

### `<property>` — expr.xml

The expression '${payload.id}' is not supported; manual conversion required.

```xml
<property name="custom" scope="axis2" type="STRING" expression="${payload.id}"/>
```

### `<property>` — expr.xml

The expression 'order/status' is not supported; manual conversion required.

```xml
<property name="HTTP_SC" scope="axis2" type="STRING" expression="order/status"/>
```

### `<property>` — expr.xml

The expression 'true' is not supported; manual conversion required.

```xml
<property name="flag" scope="default" type="BOOLEAN" expression="true"/>
```
