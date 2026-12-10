# Synapse to Ballerina migration report

4 Synapse constructs could not be automatically converted and were left as TODOs in the generated code. Each entry shows the source file and the original Synapse code; review and migrate them manually.

## Approximated endpoint configuration (4)

### `<oauth>` — AuthCodeEP.xml

Endpoint 'AuthCodeEP' uses OAuth: the generated http:Client fetches a token from its token endpoint when the program starts (Synapse fetches it on the first call), so an unreachable token endpoint stops the program from starting.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="AuthCodeEP">
    <http method="put" uri-template="https://api.example.com/v2/profiles">
        <authentication>
            <oauth>
                <authorizationCode>
                    <clientId>ac-client</clientId>
                    <clientSecret>ac-secret</clientSecret>
                    <refreshToken>ac-refresh-token</refreshToken>
                    <tokenUrl>https://idp.example.com/oauth2/token</tokenUrl>
                </authorizationCode>
            </oauth>
        </authentication>
    </http>
</endpoint>
```

### `<authorizationCode>` — AuthCodeEP.xml

Endpoint 'AuthCodeEP' uses the OAuth authorizationCode grant, which Synapse runs as a refresh-token grant against tokenUrl; it is generated as an http:OAuth2RefreshTokenGrantConfig.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="AuthCodeEP">
    <http method="put" uri-template="https://api.example.com/v2/profiles">
        <authentication>
            <oauth>
                <authorizationCode>
                    <clientId>ac-client</clientId>
                    <clientSecret>ac-secret</clientSecret>
                    <refreshToken>ac-refresh-token</refreshToken>
                    <tokenUrl>https://idp.example.com/oauth2/token</tokenUrl>
                </authorizationCode>
            </oauth>
        </authentication>
    </http>
</endpoint>
```

### `<oauth>` — ClientCredsEP.xml

Endpoint 'ClientCredsEP' uses OAuth: the generated http:Client fetches a token from its token endpoint when the program starts (Synapse fetches it on the first call), so an unreachable token endpoint stops the program from starting.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="ClientCredsEP">
    <http method="get" uri-template="https://api.example.com/v2/customers">
        <authentication>
            <oauth>
                <clientCredentials>
                    <clientId>cc-client</clientId>
                    <clientSecret>cc-secret</clientSecret>
                    <tokenUrl>https://idp.example.com/oauth2/token</tokenUrl>
                    <requestParameters>
                        <parameter name="scope">read write</parameter>
                        <parameter name="audience">customers</parameter>
                    </requestParameters>
                    <authMode>payload</authMode>
                </clientCredentials>
            </oauth>
        </authentication>
    </http>
</endpoint>
```

### `<oauth>` — PasswordEP.xml

Endpoint 'PasswordEP' uses OAuth: the generated http:Client fetches a token from its token endpoint when the program starts (Synapse fetches it on the first call), so an unreachable token endpoint stops the program from starting.

```xml
<endpoint xmlns="http://ws.apache.org/ns/synapse" name="PasswordEP">
    <http method="post" uri-template="https://api.example.com/v2/accounts">
        <authentication>
            <oauth>
                <passwordCredentials>
                    <username>alice</username>
                    <password>alice-pass</password>
                    <clientId>pw-client</clientId>
                    <clientSecret>pw-secret</clientSecret>
                    <tokenUrl>https://idp.example.com/oauth2/token</tokenUrl>
                    <authMode>header</authMode>
                </passwordCredentials>
            </oauth>
        </authentication>
    </http>
</endpoint>
```
