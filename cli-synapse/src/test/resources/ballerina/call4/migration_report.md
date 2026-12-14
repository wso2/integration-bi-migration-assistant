# Synapse to Ballerina migration report

2 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Approximated call configuration (2)

### `<call>` — fetchUser.xml

Endpoint 'UsersEP' uri-template placeholder '{uri.var.userId}' has no value here; with no uri.var.* or query.param.* property set, Synapse sends the uri-template unexpanded, which is kept. Set it manually if a mediator provides it at runtime.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
        <endpoint key="UsersEP"/>
    </call>
```

### `<call>` — fetchUser.xml

Endpoint 'UsersEP' has no method, so Synapse reuses the incoming request's method, which is not known here; GET is used.

```xml
<call xmlns="http://ws.apache.org/ns/synapse">
        <endpoint key="UsersEP"/>
    </call>
```
