# Synapse to Ballerina migration

Converts WSO2 Synapse (ESB / Micro Integrator) artifacts into a Ballerina package.

> Status: early scaffold. A focused subset of the Synapse REST API surface is supported today
> (see [Supported constructs](#supported-synapse-constructs)) and is being grown incrementally.

## What it does

Given a Synapse REST API definition, the tool generates a Ballerina package — a `main.bal`
containing the equivalent HTTP service plus a `Ballerina.toml` manifest. Each `<api>` becomes an
HTTP service, each `<resource>` becomes a resource function, and the mediators inside a resource
are translated into the function body.

## Building the project

Prerequisite: JDK 25.

Build the runnable migration jar using the Gradle wrapper from the repository root:

```sh
./gradlew :cli-synapse:synapseJar
```

This produces `cli-synapse/build/libs/synapse-migration-assistant-<version>.jar`.

## Running the migration tool

Once the jar is built, run the migration tool with the following command:

```sh
java -jar cli-synapse/build/libs/synapse-migration-assistant-<version>.jar <synapse-artifact-file> [-o|--out <output-directory>]
```

**Parameters:**
- `<synapse-artifact-file>`: Path to the Synapse artifact file to be converted.
- `-o`, `--out` `<output-directory>`: Optional. Directory to write the generated Ballerina package into.

**Output:**
- A Ballerina package (a `main.bal` and a `Ballerina.toml`) is generated. By default it is written to a directory named after the input file with a `_converted` suffix; if `-o`/`--out` is given, it is written to that directory instead.

## Supported Synapse constructs

The migration tool currently supports the following Synapse elements:

### Artifacts

| Tag | Converted to |
|-----|--------------|
| `<api>` | HTTP service |
| `<resource>` | resource function |
| `<inSequence>` | resource function body |
| `<inboundEndpoint>` (`protocol="http"`/`"https"`) | dedicated `http:Listener` (port from the `inbound.http.port` parameter) plus a wildcard service forwarding every request to the referenced `sequence` |
| `<inboundEndpoint>` (`protocol="jms"`) | dedicated `jms:Listener` (from `java.naming.factory.initial`, `java.naming.provider.url`, `transport.jms.Destination`, `transport.jms.UserName`/`Password`) plus a service with a single `onMessage` remote function forwarding every message to the referenced `sequence` |
| `<inboundEndpoint>` (`protocol="file"`) | dedicated `file:Listener` (from `transport.vfs.FileURI`) plus a service with a single `onCreate` remote function forwarding every discovered file to the referenced `sequence` |
| `<endpoint>` with an `<http>` leaf | module-level `final http:Client <name>Client` whose URL is a `configurable string <name>Url` (the static `scheme://host[:port]/path` part of `uri-template`); a static `<timeout>` `duration` with `responseAction` `fault`/`discard` becomes `timeout` (seconds); `<basicAuth>` and `<oauth>` (`clientCredentials`, `passwordCredentials`, `authorizationCode` as a refresh-token grant, `authMode`, `requestParameters`) become `auth` with configurable credentials |

### Mediators

| Tag | Converted to |
|-----|--------------|
| `<payloadFactory>` | response payload |
| `<respond>` | response return |
| `<property>` (static name only) | response header, status code, or local variable |
| `<faultSequence>` (inline or resolved `key="…"` reference to a project-level sequence) | `on fail` clause of a `do` block wrapping the resource body |
| `<call>` with `<endpoint key="…"/>` naming a converted HTTP endpoint (`blocking`, `<source>` body/property/inline, `<target>` body/property) | `check callEndpoint(ctx, <endpoint>Client, "<METHOD>", <path>, <payload>, …)` through the endpoint's `http:Client`; the response becomes `ctx.payload` (or the target property) and sets `ctx.statusCode` |

## Unsupported constructs (TODOs)

The migration never aborts on an unsupported construct. Instead, every construct with no Ballerina
translation is surfaced as a TODO so the generated package still builds around the supported parts:

- **Unsupported mediators** (e.g. `<log>`, `<filter>`, `<switch>`, `<send>`) become a `// TODO` comment
  in the generated function body, carrying the original Synapse XML and its source file. For a
  control-flow wrapper (`<filter>`, `<switch>`, `<foreach>`, `<iterate>`, `<aggregate>`, `<clone>`), the supported
  mediators nested in its branches are still converted best-effort (the wrapper's control flow is not
  applied — the TODO flags that it needs manual restructuring).
- **Unsupported top-level artifacts** (e.g. `<proxy>`, or an `<endpoint>` whose leaf is `<address>`,
  `<default>`, `<wsdl>`, `<loadbalance>`, `<failover>` or `<recipientlist>`, or one with a `key`,
  `key-expression` or `template` attribute, which Synapse resolves before looking at an `<http>` leaf) are
  reported in `migration_report.md` (they have no Ballerina construct to host an inline comment).
- **HTTP `<endpoint>` settings with no `http:Client` equivalent** (`suspendOnFailure`, `markForSuspension`,
  `retryConfig`, `enableSec`/`enableRM`/`enableAddressing`, endpoint `<property>`/`<parameter>`,
  `statistics`/`trace="enable"`, `version`, an expression timeout `duration`, an invalid `responseAction`,
  credentials given as `{…}` expressions, OAuth `customHeaders`/`proxyConfigs`, token-endpoint tuning such as
  `connectionTimeout`, and `refreshToken` on a grant other than `authorizationCode`) are reported in
  `migration_report.md`. An endpoint whose `uri-template` has no static `scheme://host` part (e.g.
  `{uri.var.url}` or a `$SYSTEM:`/`$FILE:`/`${configs.…}` reference) is reported and gets no client.
- **Credentials or a client secret given as a `$SYSTEM:`/`$FILE:`/`$CUSTOM_…`/`${configs.…}` reference**
  (resolved by MI from server configuration at deploy time) become configurables with an empty default and
  are reported, so they can be set in `Config.toml`. Such a reference in an OAuth request parameter is
  reported and left out of `optionalParams`.
- **`<inboundEndpoint>` protocols other than `http`, `https`, `jms`, `file`** (e.g. `ws`, `kafka`,
  `mqtt`, a `class=…` custom Java endpoint) have no generated listener equivalent yet and are reported
  in `migration_report.md` the same way an unsupported top-level artifact is. An `inboundEndpoint`
  parameter not mapped by its protocol (e.g. `transport.jms.ConnectionFactoryJNDIName`, `interval`,
  `transport.vfs.ActionAfterProcess`) is likewise reported rather than silently ignored.
- **A `<respond/>` mediator reached while converting a `jms`/`file` inbound endpoint's sequence** (there
  is no reply transport on these protocols) becomes an inline `// TODO` comment and is recorded in the
  report, instead of being converted; the default/implicit fault handler for these protocols only logs
  the error rather than also responding.
- **Unsupported `<property>` scopes / `remove` actions** and **unresolved `<sequence key="…"/>`
  references** become inline `// TODO` comments and are recorded in the report.
- **`<call>` forms with no static `http:Client` target** (an inline `<endpoint>`, `key-expression`, no
  `<endpoint>`, a key naming an endpoint that got no client, an RFC 6570 operator such as `{+uri.var.x}` in its
  `uri-template`), a `custom` (XPath) `<source>`, a `variable` `<target>`, an undefined source property, and the
  blocking-only `axis2xml`/`repository` attributes become inline `// TODO` comments and are recorded in the report.
  A key naming no endpoint in the project also emits `fail error(...)`, as MI faults there.

Every unsupported case is also aggregated into a `migration_report.md` at the package root (source file
+ original Synapse code per entry). The report is written only when there is at least one unsupported
case; under `--dry-run` it is printed instead of written.

## Example

Input (`HelloWorldService/helloWorld.xml`):

```xml
<api context="/HelloWorld" name="HelloWorld" xmlns="http://ws.apache.org/ns/synapse">
    <resource methods="GET" uri-template="/status/{id}">
        <inSequence>
            <payloadFactory media-type="json">
                <format>{"Hello":"World"}</format>
            </payloadFactory>
            <respond/>
        </inSequence>
    </resource>
</api>
```

Output (`main.bal`):

```ballerina
import ballerina/http;

public listener http:Listener httpListener = new (8080);

service /HelloWorld on httpListener {
    resource function get status/[string id]() returns http:Response {
        http:Response response = new;
        response.setPayload({"Hello": "World"});
        return response;
    }
}
```

## Sample conversion projects

Sample Synapse artifacts live under `cli-synapse/src/test/resources/synapse/<Name>`, paired by name
with the expected Ballerina packages under `cli-synapse/src/test/resources/ballerina/<Name>`. To add
a case, drop `synapse/<Name>/<Name>.xml` and the expected `ballerina/<Name>` package.

## Known limitations

- `<send>` is not converted yet; a generated endpoint `http:Client` is only invoked by `<call>`.
- `<call>`: MI reuses the incoming request's method when the endpoint has none. That is used when the call sits in
  a resource with a single method; elsewhere (a sequence, or a resource with no or several methods) `GET` is
  used and reported.
- `<call>`: `{uri.var.x}` / `{query.param.x}` are filled from the enclosing resource's path / query parameter of
  that name. Any other placeholder is reported: it expands to an empty string when the scope has path or query
  parameters (MI expands an undefined variable to empty once any `uri.var.*`/`query.param.*` property exists), and
  is kept unexpanded otherwise (MI then sends the `uri-template` as is). Values are inserted as is, without MI's
  RFC 6570 percent-encoding (or the `legacy-encoding:` decoding).
- `<call>`: like MI, a blocking call, or a non-blocking call to an HTTP endpoint with no `method`, appends the API
  request's path and query after the API context (MI's `REST_URL_POSTFIX`) to the endpoint URL. The generated
  `Context` carries it as `restUrlPostfix`, set by each API resource; a sequence reached from an inbound endpoint
  sees an empty postfix.
- `<call blocking="true">` fails into the fault handler on a non-2xx response other than 400, 409 and 500, as
  MI's Axis2 blocking sender does; a non-blocking call continues with any response.
- `<call blocking="true">` in a resource whose request has no body (e.g. `GET`): MI 4.7.0 keeps the inbound
  `NO_ENTITY_BODY` flag, so a following `<respond/>` sends no body unless a mediator such as `payloadFactory` sets
  one. The converted code responds with the backend's payload.
- `<call>`: MI forwards the client's request headers to the backend; the generated `Context` only holds headers
  set by transport-scope properties, so only those are sent. A non-blocking call copies the backend's response
  headers into `ctx.headers` (except framing/connection headers and `Content-Type`/`Content-Encoding`: the
  payload is decoded and its type follows the payload value); a blocking call keeps them, as MI does.
- `<call>`: a fire-and-forget call (`OUT_ONLY` set to `true`) is converted as a regular request-response call.
- `<call>` with a `property` target stores the response payload as `json`/`xml`/`string`/`byte[]` in an
  `anydata` field, not as MI's OM/JSON message, so later string conversions of it may differ (reported).
  The original payload and headers are kept, except with `<source type="body"/>`: MI then leaves the response as
  the message too.
- An HTTP endpoint with no `<timeout>` uses the Ballerina client default (30 s) rather than MI's
  transport socket timeout; a `duration` with no `responseAction` (Synapse then drops the timed-out
  message without running the fault sequence) is reported and also keeps the client default.
- An OAuth endpoint's `http:Client` fetches its first token when the program starts (`ballerina/oauth2`
  fetches eagerly and panics on failure), whereas MI fetches it on the first call. An unreachable token
  endpoint therefore stops the migrated program from starting; every OAuth endpoint is reported as approximated.
- An `https://` endpoint's `http:Client` trusts Ballerina's default truststore, not MI's client truststore
  (`deployment.toml`); a backend with a private CA needs `secureSocket` added manually.
- An endpoint whose generated names would clash with another endpoint's (e.g. `OrderEP` and `orderEP`, or
  `Orders` with OAuth and `OrdersToken`, which both need `ordersTokenUrl`), with an inbound endpoint's, or with a
  sequence function gets a numeric suffix (`orderEP2…`) on all of its generated names.
- `<proxy>` services, `<log>`, `<filter>` and other mediators/artifacts are not converted, but they no
  longer fail the migration: they are surfaced as TODOs (see [Unsupported constructs](#unsupported-constructs-todos)).
- `<outSequence>` (the out flow) is not yet migrated. `<faultSequence>` (the error flow) is now
  supported — an unresolved `key="…"` reference or a resource with no fault sequence at all falls back
  to the project-level default and is reported if unresolved.
- The response payload is set with a generic setter rather than media-type-specific ones (e.g. JSON/text/XML setters).
- The shared HTTP listener every `<api>` service binds to is fixed (port `8080`) and is not derived
  from the source artifact. An `<inboundEndpoint>` is the exception: it gets its own dedicated
  listener, e.g. an `http`/`https` one with the port read from its `inbound.http.port` parameter.
- `https` inbound endpoints model server-authentication TLS only: a `keystore` parameter becomes the
  listener's `secureSocket.key`. Mutual TLS (`truststore`/`SSLVerifyClient`) and every other TLS-related
  parameter (`HttpsProtocols`, `SSLProtocol`, `CertificateRevocationVerifier`) are reported as unsupported,
  and an `https` endpoint with no `keystore` at all falls back to a plain, unencrypted `http:Listener`.
- A `jms` inbound endpoint's generated `jms:Listener` always binds to a queue; a
  `transport.jms.DestinationType="topic"` parameter is reported as unsupported and a queue listener is
  still generated best-effort.
- A named `<sequence>` shared between an `<api>` (or an `http`/`https` inbound endpoint) and a
  `jms`/`file` inbound endpoint is converted once, independent of caller. A `<respond/>` inside such a
  shared sequence's main body (as opposed to its fault path) is not caught by the jms/file
  unsupported-respond check described above — verify manually if a sequence is reused this way.
