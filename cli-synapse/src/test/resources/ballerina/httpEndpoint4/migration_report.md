# Synapse to Ballerina migration report

17 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Unsupported artifact (1)

### `<endpoint>` — TimeoutEP.xml

Top-level '<endpoint>' artifact is not supported; manual conversion required.

```xml
<endpoint name="AddressEP" xmlns="http://ws.apache.org/ns/synapse">
        <address uri="http://localhost:9000/address"/>
    </endpoint>
```

## Unsupported endpoint configuration (15)

### `<property>` — ResilientEP.xml

Endpoint 'ResilientEP' <property> has no http:Client equivalent; manual conversion required.

```xml
<property name="X-Trace" scope="transport" value="on" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<parameter>` — ResilientEP.xml

Endpoint 'ResilientEP' <parameter> has no http:Client equivalent; manual conversion required.

```xml
<parameter name="host" value="localhost" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<http>` — ResilientEP.xml

Endpoint 'ResilientEP' <http> attribute statistics="enable" has no http:Client equivalent; manual conversion required.

```xml
statistics="enable"
```

### `<http>` — ResilientEP.xml

Endpoint 'ResilientEP' <http> attribute trace="enable" has no http:Client equivalent; manual conversion required.

```xml
trace="enable"
```

### `<http>` — ResilientEP.xml

Endpoint 'ResilientEP' <http> attribute version="2.0" has no http:Client equivalent; manual conversion required.

```xml
version="2.0"
```

### `<enableSec>` — ResilientEP.xml

Endpoint 'ResilientEP' <enableSec> has no http:Client equivalent; manual conversion required.

```xml
<enableSec policy="conf:/repository/policy.xml" xmlns="http://ws.apache.org/ns/synapse"/>
```

### `<suspendOnFailure>` — ResilientEP.xml

Endpoint 'ResilientEP' <suspendOnFailure> has no http:Client equivalent; manual conversion required.

```xml
<suspendOnFailure xmlns="http://ws.apache.org/ns/synapse">
            <errorCodes>101503</errorCodes>
            <initialDuration>1000</initialDuration>
            <progressionFactor>2</progressionFactor>
            <maximumDuration>60000</maximumDuration>
        </suspendOnFailure>
```

### `<markForSuspension>` — ResilientEP.xml

Endpoint 'ResilientEP' <markForSuspension> has no http:Client equivalent; manual conversion required.

```xml
<markForSuspension xmlns="http://ws.apache.org/ns/synapse">
            <errorCodes>101504,101505</errorCodes>
            <retriesBeforeSuspension>3</retriesBeforeSuspension>
            <retryDelay>100</retryDelay>
        </markForSuspension>
```

### `<retryConfig>` — ResilientEP.xml

Endpoint 'ResilientEP' <retryConfig> has no http:Client equivalent; manual conversion required.

```xml
<retryConfig xmlns="http://ws.apache.org/ns/synapse">
            <disabledErrorCodes>101507</disabledErrorCodes>
        </retryConfig>
```

### `<duration>` — ResilientEP.xml

Endpoint 'ResilientEP' timeout duration '{get-property('backendTimeout')}' is evaluated per message; the generated http:Client keeps its default timeout. Manual conversion required.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="ResilientEP">
    <http method="get" statistics="enable" trace="enable" uri-template="http://localhost:9000/resilient" version="2.0">
        <enableSec policy="conf:/repository/policy.xml"/>
        <timeout>
            <duration>{get-property('backendTimeout')}</duration>
            <responseAction>fault</responseAction>
        </timeout>
        <suspendOnFailure>
            <errorCodes>101503</errorCodes>
            <initialDuration>1000</initialDuration>
            <progressionFactor>2</progressionFactor>
            <maximumDuration>60000</maximumDuration>
        </suspendOnFailure>
        <markForSuspension>
            <errorCodes>101504,101505</errorCodes>
            <retriesBeforeSuspension>3</retriesBeforeSuspension>
            <retryDelay>100</retryDelay>
        </markForSuspension>
        <retryConfig>
            <disabledErrorCodes>101507</disabledErrorCodes>
        </retryConfig>
    </http>
    <property name="X-Trace" scope="transport" value="on"/>
    <parameter name="host" value="localhost"/>
</endpoint>
```

### `<responseAction>` — TimeoutEP.xml

Endpoint 'NeverEP' timeout responseAction 'never' is not accepted by Synapse (only 'discard' and 'fault'); the generated http:Client keeps its default timeout.

```xml
<endpoint name="NeverEP" xmlns="http://ws.apache.org/ns/synapse">
        <http uri-template="http://localhost:9000/never">
            <timeout>
                <duration>5000</duration>
                <responseAction>never</responseAction>
            </timeout>
        </http>
    </endpoint>
```

### `<connectionTimeout>` — TimeoutEP.xml

Endpoint 'DynamicCredsEP' <connectionTimeout> has no http:Client equivalent; manual conversion required.

```xml
<connectionTimeout xmlns="http://ws.apache.org/ns/synapse">10000</connectionTimeout>
```

### `<authentication>` — TimeoutEP.xml

Endpoint 'DynamicCredsEP' resolves its credentials from a per-message expression, so no auth configuration is generated; manual conversion required.

```xml
<endpoint name="DynamicCredsEP" xmlns="http://ws.apache.org/ns/synapse">
        <http uri-template="http://localhost:9000/dynamic-creds">
            <authentication>
                <oauth>
                    <clientCredentials>
                        <clientId>{$ctx:clientId}</clientId>
                        <clientSecret>secret</clientSecret>
                        <tokenUrl>http://localhost:9000/token</tokenUrl>
                        <connectionTimeout>10000</connectionTimeout>
                    </clientCredentials>
                </oauth>
            </authentication>
        </http>
    </endpoint>
```

### `<http>` — TimeoutEP.xml

Endpoint 'DynamicUrlEP' uri-template has no static scheme://host base URL, so no http:Client is generated; manual conversion required.

```xml
<endpoint name="DynamicUrlEP" xmlns="http://ws.apache.org/ns/synapse">
        <http method="get" uri-template="{uri.var.backendUrl}"/>
    </endpoint>
```

### `<http>` — TimeoutEP.xml

Endpoint 'DynamicPortEP' uri-template has no static scheme://host base URL, so no http:Client is generated; manual conversion required.

```xml
<endpoint name="DynamicPortEP" xmlns="http://ws.apache.org/ns/synapse">
        <http method="get" uri-template="http://localhost:{uri.var.port}/orders"/>
    </endpoint>
```

## Approximated endpoint configuration (1)

### `<responseAction>` — TimeoutEP.xml

Endpoint 'NoActionEP' sets a timeout duration without a responseAction, so Synapse drops a timed-out message without running the fault sequence; the generated http:Client keeps its default timeout, after which the call fails.

```xml
<endpoint name="NoActionEP" xmlns="http://ws.apache.org/ns/synapse">
        <http uri-template="http://localhost:9000/no-action">
            <timeout>
                <duration>5000</duration>
            </timeout>
        </http>
    </endpoint>
```
