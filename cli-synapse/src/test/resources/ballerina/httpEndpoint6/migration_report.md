# Synapse to Ballerina migration report

8 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported artifact (2)

### `<endpoint>` — ResolvedEP.xml

Top-level '<endpoint>' artifact is not supported; manual conversion required.

```xml
<endpoint key="OrderEP" name="KeyedEP" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<endpoint>` — ResolvedEP.xml

Top-level '<endpoint>' artifact is not supported; manual conversion required.

```xml
<endpoint name="TemplatedEP" template="EpTemplate" uri="http://localhost:9004/t" xmlns="http://ws.apache.org/ns/synapse"/>
```

## Approximated endpoint configuration (4)

### `<username>` — OrdersEndpoint.xml

Endpoint 'Orders' username '$SYSTEM:ORDERS_USER' is resolved from server configuration at deploy time; set the configurable 'orders2Username' in Config.toml.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="Orders">
    <http method="post" uri-template="http://localhost:9002/orders">
        <authentication>
            <basicAuth>
                <username>$SYSTEM:ORDERS_USER</username>
                <password>${configs.orders.password}</password>
            </basicAuth>
        </authentication>
    </http>
</endpoint>
```

### `<password>` — OrdersEndpoint.xml

Endpoint 'Orders' password '${configs.orders.password}' is resolved from server configuration at deploy time; set the configurable 'orders2Password' in Config.toml.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="Orders">
    <http method="post" uri-template="http://localhost:9002/orders">
        <authentication>
            <basicAuth>
                <username>$SYSTEM:ORDERS_USER</username>
                <password>${configs.orders.password}</password>
            </basicAuth>
        </authentication>
    </http>
</endpoint>
```

### `<oauth>` — ResolvedEP.xml

Endpoint 'ResolvedParamEP' uses OAuth: the generated http:Client fetches a token from its token endpoint when the program starts (Synapse fetches it on the first call), so an unreachable token endpoint stops the program from starting.

```xml
<endpoint name="ResolvedParamEP" xmlns="http://ws.apache.org/ns/synapse">
        <http method="get" uri-template="http://localhost:9003/params">
            <authentication>
                <oauth>
                    <clientCredentials>
                        <clientId>id</clientId>
                        <clientSecret>$FILE:client_secret</clientSecret>
                        <tokenUrl>http://localhost:9003/token</tokenUrl>
                        <requestParameters>
                            <parameter name="resource">$CUSTOM_RESOURCE:value</parameter>
                            <parameter name="sc&quot;ope">a\b</parameter>
                        </requestParameters>
                    </clientCredentials>
                </oauth>
            </authentication>
        </http>
    </endpoint>
```

### `<clientSecret>` — ResolvedEP.xml

Endpoint 'ResolvedParamEP' clientSecret '$FILE:client_secret' is resolved from server configuration at deploy time; set the configurable 'resolvedParamEPClientSecret' in Config.toml.

```xml
<endpoint name="ResolvedParamEP" xmlns="http://ws.apache.org/ns/synapse">
        <http method="get" uri-template="http://localhost:9003/params">
            <authentication>
                <oauth>
                    <clientCredentials>
                        <clientId>id</clientId>
                        <clientSecret>$FILE:client_secret</clientSecret>
                        <tokenUrl>http://localhost:9003/token</tokenUrl>
                        <requestParameters>
                            <parameter name="resource">$CUSTOM_RESOURCE:value</parameter>
                            <parameter name="sc&quot;ope">a\b</parameter>
                        </requestParameters>
                    </clientCredentials>
                </oauth>
            </authentication>
        </http>
    </endpoint>
```

## Unsupported endpoint configuration (2)

### `<http>` — ResolvedEP.xml

Endpoint 'ResolvedUrlEP' uri-template '$SYSTEM:BACKEND_URL' is resolved from server configuration at deploy time, so no http:Client is generated; manual conversion required.

```xml
<endpoint name="ResolvedUrlEP" xmlns="http://ws.apache.org/ns/synapse">
        <http method="get" uri-template="$SYSTEM:BACKEND_URL"/>
    </endpoint>
```

### `<parameter>` — ResolvedEP.xml

Endpoint 'ResolvedParamEP' OAuth request parameter 'resource' is resolved from server configuration ('$CUSTOM_RESOURCE:value') at deploy time, so it is left out of optionalParams; manual conversion required.

```xml
<endpoint name="ResolvedParamEP" xmlns="http://ws.apache.org/ns/synapse">
        <http method="get" uri-template="http://localhost:9003/params">
            <authentication>
                <oauth>
                    <clientCredentials>
                        <clientId>id</clientId>
                        <clientSecret>$FILE:client_secret</clientSecret>
                        <tokenUrl>http://localhost:9003/token</tokenUrl>
                        <requestParameters>
                            <parameter name="resource">$CUSTOM_RESOURCE:value</parameter>
                            <parameter name="sc&quot;ope">a\b</parameter>
                        </requestParameters>
                    </clientCredentials>
                </oauth>
            </authentication>
        </http>
    </endpoint>
```
