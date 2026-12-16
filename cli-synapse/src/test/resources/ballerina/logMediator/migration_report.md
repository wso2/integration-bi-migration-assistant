# Synapse to Ballerina migration report

10 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported log attribute (2)

### `<log>` — logMediator.xml

Unrecognized log level 'verbose'; falling back to 'simple'.

```xml
<log level="verbose">
```

### `<log>` — logMediator.xml

Unrecognized log category 'SEVERE'; falling back to 'INFO'.

```xml
<log category="SEVERE">
```

## Unsupported log child (1)

### `<log>` — logMediator.xml

A <log> child other than <property> or <message> is not supported; manual conversion required.

```xml
<foo xmlns="http://ws.apache.org/ns/synapse">not a real log child</foo>
```

## Unsupported log property (4)

### `<log>` — logMediator.xml

The expression of log property 'text' could not be converted; the property is omitted from the logged message. Manual conversion required.

```xml
<property name="text" expression="fn:concat('Stock price - ',get-property('stock_price'))"/>
```

### `<log>` — logMediator.xml

The expression of log property 'first' could not be converted; the property is omitted from the logged message. Manual conversion required.

```xml
<property name="first" expression="json-eval($.items[0].name)"/>
```

### `<log>` — logMediator.xml

The expression of log property 'unknown' could not be converted; the property is omitted from the logged message. Manual conversion required.

```xml
<property name="unknown" expression="get-property('notSet')"/>
```

### `<log>` — logMediator.xml

The expression of log property 'blank' could not be converted; the property is omitted from the logged message. Manual conversion required.

```xml
<property name="blank" expression=" "/>
```

## Unsupported log feature (3)

### `<log>` — logMediator.xml

MI 4.4's <message> template is not supported and is omitted from the logged message. Manual conversion required.

```xml
<message xmlns="http://ws.apache.org/ns/synapse">Order ${payload.id}</message>
```

### `<log>` — logMediator.xml

MI 4.4's log attribute logMessageID="true" is not supported and is ignored. Manual conversion required.

```xml
<log logMessageID="true">
```

### `<log>` — logMediator.xml

MI 4.4's log attribute logFullPayload="true" is not supported and is ignored. Manual conversion required.

```xml
<log logFullPayload="true">
```
