# Synapse to Ballerina migration report

1 Synapse construct could not be automatically converted and was left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Approximated endpoint configuration (1)

### `<oauth>` — OrdersEP.xml

Endpoint 'Orders' uses OAuth: the generated http:Client fetches a token from its token endpoint when the program starts (Synapse fetches it on the first call), so an unreachable token endpoint stops the program from starting.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="Orders">
    <http uri-template="http://localhost:9000/orders">
        <authentication>
            <oauth>
                <clientCredentials>
                    <clientId>id</clientId>
                    <clientSecret>secret</clientSecret>
                    <tokenUrl>http://localhost:9000/token</tokenUrl>
                    <requestParameters>
                        <parameter name="scope">read
write	all</parameter>
                    </requestParameters>
                </clientCredentials>
            </oauth>
        </authentication>
    </http>
</endpoint>
```
