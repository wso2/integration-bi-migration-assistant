# Synapse → Ballerina migration tool

Engine: `synapse/` (packages `synapse.reader`, `synapse.model`, `synapse.converter[.bir.mediators]`, `synapse.expression`).
CLI + almost all tests: `cli-synapse/`. Root CLAUDE.md code-style rules apply.

## Build & test
- Build: `./gradlew :cli-synapse:build` (also builds `:synapse` and `:common`; runs checkstyle + spotbugs)
- Jar: `./gradlew :cli-synapse:synapseJar` → `cli-synapse/build/libs/synapse-migration-assistant-<ver>.jar`
- Tests: `./gradlew :cli-synapse:test` (conversion/reader/expression suites), `./gradlew :synapse:test` (class-mediator unit tests only)
- Both modules run TestNG through `src/test/resources/testng.xml`. A new test class must be added there, or it won't run.
- Single conversion case: there's no CLI flag for it. Temporarily uncomment the `.filter(...contains("sequence1"))` line in
  `SynapseProjectConversionTest.projectTestCaseProvider()` (cli-synapse/src/test/java/synapse/converter/) and put in the case name.
  Revert it before finishing.
- Regenerate expected output: temporarily set `UPDATE_EXPECTED = true` in `cli-synapse/src/test/java/synapse/converter/TestUtils.java`,
  run the tests, set it back to `false`, then review the diff of `ballerina/<case>/` with `git diff -w`.

## Adding support for a Synapse element
Every element goes through the same pipeline: XML → `synapse.model` record → `BIRConverter` → `BallerinaModel` → `.bal`.
First decide which kind of element it is, because that decides where it hooks in:
- **Top-level artifact** (a root tag or a child of `<definitions>`, e.g. `api`, `sequence`, `inboundEndpoint`; today
  `proxy`, `endpoint`, `localEntry`, `template`, `task`… fall through to `UnsupportedArtifact`)
- **Mediator** (a child of a sequence, e.g. `property`, `respond`, `payloadFactory`, `class`; unknown ones become `Unsupported`)
- **Sub-element** of an existing node (e.g. an inbound-endpoint parameter, a resource attribute, a fault sequence). Extend
  the parent's record, reader method and converter. You don't need a new `Kind` or a new registration.

Steps:
1. **Model**: in `synapse/model/Synapse.java`, add a `Kind` value and a record implementing `SynapseNode`. The first
   component is `Kind kind`, and a convenience constructor fills it in. Put a comment above the record showing the XML shape.
2. **Reader**: in `synapse/reader/SynapseModelGenerator.java`, add a `*_TAG` constant and a `readXxx(Element)` method
   (use `childElements` and `serializeElement`). Then add a `case`:
   - artifact: in `readArtifact(Element)`. Follow `readApi` / `readInboundEndpoint`, which throw
     `IllegalArgumentException` when a required attribute such as `name` is missing.
   - mediator: in `readMediator(Element)`. Follow `readProperty` / `readPayloadFactory`. If the tag is in
     `CONTAINER_MEDIATOR_TAGS`, remove it from there.
3. **Dependencies** (artifacts, and any element that nests mediators or references other artifacts by key):
   - `DependencyGraph.artifactNode`: add a `case` so the artifact becomes a graph node.
   - `DependencyResolver`: update the artifact-matching switch and `collectSequenceKeys`.
4. **Converter**, implementing `BIRConverter<C>`:
   - artifact: `synapse/converter/bir/`, `BIRConverter<ConversionContext>`. Follow `SequenceConverter`, `APIConverter`
     and `InboundEndpointConverter`, and register it in `ROOT_CONVERTERS` (`synapse/converter/SynapseConverter.java`).
   - mediator: `synapse/converter/bir/mediators/`, `BIRConverter<ScopeContext>`. Follow `RespondConverter` (smallest) or
     `SequenceMediatorConverter`. Call `context.ensureContextAvailable()` before emitting code that uses `ctx`, and add
     statements to `context.statements()`. Register it in `MEDIATOR_CONVERTERS` (`synapse/converter/bir/MediatorConverters.java`).
   - Both registries are `Map.of`, which takes at most 10 entries. Switch to `Map.ofEntries` before going past 10.
5. **Test resources**: add the input `cli-synapse/src/test/resources/synapse/<element>N/*.xml` and the expected project
   `cli-synapse/src/test/resources/ballerina/<element>N/` (`Ballerina.toml`, `.bal` files, and `migration_report.md` if
   anything is unsupported). The data provider picks up new directories automatically, and every file is compared,
   so stray or missing files fail the test. Cover the happy path plus at least one unsupported attribute.
   For an artifact that others reference, also add a case under `dependency-graph/` (`DependencyGraphTest`).
   Reader-only behaviour is tested in `SynapseConfigReaderTest`.
6. **Docs**: in `synapse/README.md`, add a row to the Artifacts or Mediators table and remove the element from
   "Unsupported constructs" and "Known limitations".

## Unsupported attributes / elements
Don't throw for unsupported features. Throw only when input is malformed (e.g. a missing required `name`). For an unsupported feature, do both of these:
- Add an inline comment with `context.statements().add(new Statement.Comment("TODO: <what> ...\nOriginal Synapse:\n" + rawXml))`
- Add a report entry with `context.shared().reportUnsupported(new UnsupportedEntry(category, tag, context.shared().currentFile(), detail, rawXml))`
  (this feeds `migration_report.md`, grouped by category)

Copy `PropertyConverter.reportUnsupported` / `RespondConverter.reportUnsupportedRespond`. Unknown tags are already
handled: mediators go through `UnsupportedConverter` (category "Unsupported mediator") and artifacts through
`UnsupportedArtifact` (category "Unsupported artifact").

## Reuse before adding helpers
- `PropertyConverter.resolveExpression(...)` handles any `expression=` attribute: it parses, emits, adds the warning
  comment and the xmldata import, and returns `Optional.empty()` if the expression is unsupported.
- `SynapseExpressionParser` / `SynapseExpressionEmitter`: lower-level expression conversion.
- `TypeConverter` (`convertLiteral`, `convertAnyData`, `requireConvertToXml`)
- `ScopeContext`: `statements()`, `importStatements()`, `markResponded()` / `isResponded()`, `supportsReply()`
  (false for jms/file inbound endpoints)
- `ConversionContext` (`context.shared()`): `addProperty`, `addFunction`, `addRecord`, `addImports`, `sequenceMetadata`
- Generated code works on `ctx` (`ctx.payload`, `ctx.variables.<n>`, `ctx.headers[...]`, `ctx.statusCode`), and
  functions return `error?`.

## Conventions
- Make minimal changes, and reuse the helpers above before adding new ones.
- Test resources must use LF line endings. The comparison ignores CRLF, but files regenerated on Windows show up as
  whole-file diffs. Check them with `git diff -w`.

## Workflow
- For any new element, draft a plan first and wait for approval before coding. The plan should give the element's kind
  (artifact, mediator or sub-element), the XML shapes to support, the Ballerina output, and the unsupported attributes.
