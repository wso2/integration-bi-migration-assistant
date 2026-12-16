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

### Mediators

| Tag | Converted to |
|-----|--------------|
| `<payloadFactory>` | response payload |
| `<respond>` | response return |
| `<property>` (static name only) | response header, status code, or local variable |
| `<filter>` | `if`/`else` (see [Filter conditions](#filter-conditions)); `<then>`/`<else>` mediators or a `sequence="…"` key become the branches, and mediators placed directly under `<filter>` form the single then-branch |
| `<switch>` | `match` statement (see [Switch cases](#switch-cases)); each `<case>` becomes a clause in order and `<default>` becomes the `_` clause |
| `<faultSequence>` (inline or resolved `key="…"` reference to a project-level sequence) | `on fail` clause of a `do` block wrapping the resource body |

### Filter conditions

A `<filter>` condition is converted when it is one of:

- `source="…" regex="…"`: `` re `<regex>`.isFullMatch(<source>) ``. As in MI, the regex must match the
  whole source value. A leading `(?i)`-style flag group becomes `(?i:…)`; any other pattern Ballerina can't
  parse (possessive quantifiers, `\Q…\E`, …) is reported as an unsupported condition.
- `xpath="…"` in this XPath subset: `operand = 'text'`, `operand != 'text'`, a bare `operand` or
  `boolean(operand)`, `true()`, `false()`, `not(…)`, `and`, `or` and parentheses. An operand is anything
  the expression converter supports (`$ctx:name`, `get-property('name')`, `$trp:Header`, `$axis2:HTTP_SC`,
  `//payload/xpath`, `$body/…`). A bare operand follows XPath `boolean()` through the generated
  `xpathBoolean` helper: a boolean property as is, a number when non-zero, anything else when its string
  is non-empty. An unset `$ctx:` property reads as `""`. A `$ctx:` property only a caller sets still
  converts, but `get-property('name')` needs the property set earlier in conversion order. A comparison or
  `boolean()` on a payload or property XPath becomes a single `xmldata:transform(…, boolean)` test, so it
  keeps XPath 1.0 semantics (any matching node, existence, an absent node). An XPath over an unset
  property or an empty payload finds no node. An XPath `source` that matches no node reads as `""`.

A `<respond/>` in only one branch ends the resource with `return;`. Inside a sequence it also sets
`ctx.responded`, a `Context` field added only when needed, and every caller returns when it is set. If both
branches respond, mediators after the filter are not converted.

Any other condition, such as `${…}` Synapse expressions, `json-eval(…)`, numeric or relational comparisons,
or a filter with no condition, keeps the `if`/`else` structure. Its condition becomes
`check unsupportedFilterCondition("…")`, which fails at runtime until rewritten, and it is reported in
`migration_report.md`. Children MI never executes (mediators next to a `<then>`, an `<else>` without a
`<then>`) are reported too. `description`, `traceFilter`, `trace` and `statistics` are ignored.

### Switch cases

A `<switch>` becomes a `match` on its `source`, which supports the same forms as a filter `source`
(properties, `$trp:`/`$axis2:` headers, `get-property('name')`, payload XPath). As in MI, the cases are tried
in order, the first whose regex matches the whole value runs, `<default>` runs when none matches, and with
no `<default>` the flow simply continues. A property or header source is matched as `string?`
(`convertToOptionalString`): MI skips every case when it is unset, so nil only reaches the `_` clause. A
payload XPath that matches no node reads as `""`, as in MI.

- A regex that is only `|`-separated literals (`gold`, `silver|bronze`) becomes constant patterns
  (`"silver"|"bronze" => {…}`). A value an earlier constant clause already takes is dropped, since neither
  MI nor Ballerina can reach it; a case left with no value is dropped with a comment.
- Any other regex becomes a guarded clause, `` var switchValue if re `<regex>`.isFullMatch(switchValue) ``
  (with a `switchValue is string &&` test first for a property or header source).
  A switch nested in another switch's clause uses `switchValue1`, `switchValue2`, and so on. A leading
  `(?i)`-style flag group becomes `(?i:…)`.
- With no `<case>` at all, the `<default>` mediators run unconditionally, as in MI.

`<respond/>` in a branch is handled as for `<filter>`: a responding clause ends with `return;` (inside a
sequence it also sets `ctx.responded`), and when every clause responds and there is a `<default>`, mediators
after the switch are not converted.

A `${…}` or `json-eval(…)` source, or a missing one, becomes `match check unsupportedSwitchSource("…")`. A
case regex Ballerina can't parse (lookaround, possessive quantifiers, a backtick, …) or a missing `regex`
becomes `_ if check unsupportedSwitchCase("…") => {…}`. Both fail at runtime when reached and are reported
in `migration_report.md`, as are children MI never executes (anything but `<case>`, and every `<default>`
after the first). `description`, `traceFilter`, `trace` and `statistics` are ignored.

## Unsupported constructs (TODOs)

The migration never aborts on an unsupported construct. Instead, every construct with no Ballerina
translation is surfaced as a TODO so the generated package still builds around the supported parts:

- **Unsupported mediators** (e.g. `<log>`, `<call>`) become a `// TODO` comment
  in the generated function body, carrying the original Synapse XML and its source file. For a
  control-flow wrapper (`<foreach>`, `<iterate>`, `<aggregate>`, `<clone>`), the supported
  mediators nested in its branches are still converted best-effort (the wrapper's control flow is not
  applied — the TODO flags that it needs manual restructuring).
- **Unsupported top-level artifacts** (e.g. `<proxy>`, `<endpoint>`) are reported in
  `migration_report.md` (they have no Ballerina construct to host an inline comment).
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

- `<proxy>` services, `<log>` and other mediators/artifacts are not converted, but they no
  longer fail the migration: they are surfaced as TODOs (see [Unsupported constructs](#unsupported-constructs-todos)).
- A called sequence that responds in only one `<filter>` branch returns from its own function, but the
  caller keeps mediating (MI stops the whole flow). The sequence function would need to signal that it
  responded, which is a follow-up change.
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
