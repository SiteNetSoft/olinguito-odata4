# Full repository review (2026-12-24)

Scope: everything the 5.0.1 review did not cover line by line (see the four `2026-12-16-*.md` files
for the request path, the URI parser, the JSON serializer and the client), plus a second look at the
code those fixes touched. Base: `master` at 5.0.1 + `5.0.2-SNAPSHOT`, Quarkus bumped to 3.40.2.1 first.

Review lens: correctness, security (XXE, DoS through recursion or allocation, injection, information
leaks, integer overflow), thread safety of shared objects, resource leaks, spec gaps that bite a
consumer, dead or misleading code. Severity: **Critical** (one request can take the process down or
leak data broadly), **Important** (a client can cause a 500, a crash of the worker thread, or a
security weakness under a common configuration), **Minor** (everything else worth recording).

Every Critical and Important finding is fixed with a regression test that failed before the fix.

## Summary

| Area | Critical | Important | Minor (fixed) | Minor (deferred) |
|------|---------:|----------:|--------------:|-----------------:|
| A. `server-core` deserializers, XML serializer, debug, batch, ETag, Prefer | 0 | 3 | 2 | 7 |
| B. `server-core-ext` | 0 | 1 | 1 | 3 |
| C. `commons-core` / `commons-api` primitive types and EDM | 1 | 2 | 0 | 3 |
| D. `client-core`, client transports (second pass) | 0 | 0 | 0 | 0 (see 2026-12-16 D1-D7) |
| E. Netty, servlet (jakarta + javax), Quarkus adapters | 0 | 0 | 0 | 3 |
| F. `ext/client-proxy`, `ext/pojogen-maven-plugin` | 0 | 0 | 0 | 2 |
| G. Build, CI, dependency hygiene | 0 | 0 | 4 | 4 |
| **Total** | **1** | **6** | **7** | **22** |

Top findings:

1. **C-C1 (Critical)** `Edm.Decimal` expanded `1E999999999` to a billion-digit string: one request
   body, Decimal key predicate or function parameter exhausted the heap.
2. **C-I1 (Important)** `Edm.Decimal` and `Edm.Duration` literal expressions backtracked in quadratic
   time: a 1 MB Decimal string (IEEE754Compatible JSON) kept a worker thread busy for minutes.
3. **A-I3 (Important)** the HTML debug page reflected request text without escaping (XSS when debug
   output is enabled).
4. **A-I2 (Important)** deeply nested Atom bodies ended in `StackOverflowError` on Java 17 and 21.
5. **A-I1 / B-I1 / C-I2 (Important)** malformed bodies, `$entity` requests and out-of-range dates were
   500s with an ERROR log instead of 400s.

## A. `server-core`

Files read: `deserializer/json/*`, `deserializer/xml/*`, `deserializer/batch/*`,
`deserializer/FixedFormatDeserializerImpl`, `batchhandler/**`, `serializer/xml/*` (escaping and
writer setup), `serializer/utils/*` (spot checks), `debug/*`, `etag/*`, `prefer/*`.
`uri/validator` and `uri/queryoption/apply` were covered by the 2026-12-16 URI parser review and only
spot-checked.

### A-I1 — Important — malformed XML bodies are 500s (fixed)

- Where: `deserializer/xml/ODataXmlDeserializer.java` — `entity()` (`link.getRel().startsWith` with no
  `rel`; `URI.create(xml:base)`, `URI.create(src)`), `inline()` (`getNavigationProperty(title)` is null
  for an unknown or missing `title`), `entityRef()` and `entityReferences()` (`m:ref` without `id`),
  `count()` (`Integer.parseInt`), `skipBeforeFirstStartElement()` (empty body throws
  `IllegalArgumentException`).
- Failure: `POST` an Atom entry with `<atom:link href="x"/>` → `NullPointerException` → 500 and an
  ERROR log line with a stack trace for every such request.
- Fix: explicit checks for the link `rel` and the navigation property
  (`NAVIGATION_PROPERTY_NOT_FOUND`), and every public method maps a remaining `RuntimeException` to
  `DeserializerException` with the new key `INVALID_PAYLOAD` (400, "The request body is malformed.").
  The JSON deserializer got the same safety net; one real case there: a 4.01 delta entry
  `{"@removed":{...}}` without `@id` was a `NullPointerException` (`ODataJsonDeserializer.java:524`).
- Tests: `server-test` `DeserializerRobustnessTest` (`xmlLinkWithoutRel`,
  `xmlNavigationLinkWithUnknownTitle`, `xmlInvalidBaseUri`, `xmlEntityReferenceWithoutId`,
  `jsonDeltaRemovedEntityWithoutId`).

### A-I2 — Important — deeply nested Atom bodies overflow the stack (fixed)

- Where: `ODataXmlDeserializer` reads `m:inline` entries (`entity` → `inline` → `entity`) and nested
  complex values (`complex` → `property` → `valuable`) recursively, with no depth bound.
- Failure: 5,000 nested inline entries (about 1 MB) on a 512 KB worker stack: `StackOverflowError` on
  Java 17 and 21. Java 25's StAX parser stops at its own element-depth default, which hides the problem
  on the newest JDK only. A `StackOverflowError` is an `Error`: it escapes every `catch (Exception)`.
- Fix: the reader returned by `getReader` counts element depth and fails past 100 levels (about 30
  inline levels) with `INVALID_PAYLOAD` (400). 100 is the JDK parser's own default since Java 24; that
  JDK limit is switched off on the shared factory where supported (`jdk.xml.maxElementDepth=0`), so the
  same check and message key apply on every JDK. (First version: 500 levels and `IO_EXCEPTION`;
  changed in the fix wave below.) The JSON side is bounded by Jackson's nesting limit.
- Tests: `DeserializerRobustnessTest.xmlDeeplyNestedInlineEntities` (red on Java 21 before the fix),
  `xmlModerateNestingStillWorks`, `jsonDeeplyNestedInlineEntities` (guard: already 400 through
  Jackson's `StreamReadConstraints`).

### A-I3 — Important — reflected XSS in the HTML debug page (fixed)

- Where: `debug/DebugTabUri.appendHtml` wrote the JSON of the resource path, `$filter`, `$orderby`,
  `$expand`, `$search` and `$apply` straight into the HTML (Jackson does not escape `<`), and
  `DebugResponseHelperImpl.appendHtmlTable` wrote option names unescaped (custom query option names are
  arbitrary request text). `DebugTabRequest` did the same for header names.
- Failure: with debug output enabled (Quarkus `quarkus.odata.debug=true`, or a servlet application
  that registers `DefaultDebugSupport`, which authorises every caller), a link such as
  `.../People?$search="<img src=x onerror=...>"&odata-debug=html` runs script in the service's origin.
- Fix: JSON blocks go through an HTML-escaping writer; table names and header names are escaped.
- Test: `server-core` `DebugTabUriTest.htmlEscapesRequestText`.

### A-M1 — Minor — shared `XMLInputFactory` reconfigured on every call (fixed)

`ODataXmlDeserializer.getReader` called `setProperty` on the static factory for each request while
other threads created readers from it. Now configured once in a static initializer.

### A-M2 — Minor — unknown Content-ID reference in a change set is a 500 (fixed)

`BatchReferenceRewriter.replaceReference` threw `ODataRuntimeException` for `$7/...` when no earlier
part had `Content-ID: 7`; it now throws `BatchDeserializerException` (`INVALID_CONTENT_ID`, 400).
Test: `BatchReferenceRewriterTest`.

### Checked and clean

- XXE and entity expansion: the server XML deserializer disables DTD support and external entities;
  with the JDK's StAX implementation a billion-laughs body is rejected (test
  `xmlEntityExpansionIsNotPerformed`). `MetadataParser` (`server-core-ext`) and the client parsers set
  the same properties (client: see 2026-12-16 M8).
- JSON depth and sizes: Jackson's default `StreamReadConstraints` (nesting 1000, number length 1000,
  string length 20 M) apply to every tree the deserializer builds; a constraint violation is an
  `IOException` mapped to 400.
- Batch: boundaries are `Pattern.quote`d; header lines are matched by a linear expression; a change set
  inside a change set is not parsed recursively; Content-ID mappings are per batch request.
- XML serializer: all text goes through `XMLStreamWriter` (escaped); no `writeRaw`/`writeCData`.
- `If-Match` / `If-None-Match` and `Prefer` parsers: values never reach messages; see A-D4 for cost.

## B. `server-core-ext`

Files read: `ServiceDispatcher`, `ServiceRequest`, `ErrorHandler`, `ReferenceLoader`,
`MetadataParser` (factory setup, reference resolution), `requests/DataRequest` and `BatchRequest`
(spot checks), `RequestURLHierarchyVisitor`.

### B-I1 — Important — `$entity` requests are 500s (fixed)

- Where: `ServiceDispatcher.executeIdOption` (`StringTokenizer(query)` with a null query,
  `URI.create(Decoder.decode(...))`), `ServiceRequest.parseLink` (`(DataRequest) dispatcher.request`).
- Failure: `GET /$entity` (no query) → `NullPointerException`; `$id=%25zz` →
  `IllegalArgumentException`; `$id=<service>/$metadata` → `ClassCastException`. All three are 500 with
  an ERROR log. Also, the `first` flag was never cleared, so `?$id=..&a=1&b=2` became `path?a=1?b=2`.
- Fix: missing `$id` → `UriParserSyntaxException` (`ENTITYID_MISSING_SYSTEM_QUERY_OPTION_ID`), invalid
  URI → `UriParserSyntaxException` (`SYNTAX`), a link that is not an entity →
  `UriParserSemanticException` (`ONLY_FOR_ENTITY_TYPES`); all 400. Options are joined with `&`.
- Test: `server-adapter-servlet` `ServiceDispatcherTest.entityIdErrorsAreClientErrors`.

### B-M1 — Minor — reference and vocabulary streams never closed (fixed)

`ReferenceLoader.loadReferenceSchemas` and `loadLocalVocabularySchema` opened streams (URL connections
for remote references) and never closed them. Now try-with-resources.

## C. `commons-core` and `commons-api`

Files read: every class in `edm/primitivetype` (literal patterns, conversions, overflow paths),
`AbstractEdm` and `EdmEntityContainerImpl` (cache thread safety), `EdmTypeInfo`, `Encoder`/`Decoder`
(spot checks).

### C-C1 — Critical — `Edm.Decimal` exponent expansion exhausts the heap (fixed)

- Where: `EdmDecimal.validatePrecisionAndScale` (both overloads) called
  `new BigDecimal(value).toPlainString()` whenever the literal had an exponent, and `valueToString`
  wrote `toPlainString()` without a bound.
- Failure: `{"Price":1e999999999}` (Jackson reads it as a `BigDecimal`), a Decimal key predicate
  `Products(1E999999999)`, a Decimal function parameter, or in IEEE754Compatible mode the JSON string
  `"1E999999999"`: `toPlainString` builds a string of a billion characters → `OutOfMemoryError` (or
  minutes of CPU and a heap spike that takes down unrelated requests). Without Precision/Scale facets the
  value was even accepted, and writing it back did the same.
- Fix: the digit counts are computed from `precision()`, `scale()` and `stripTrailingZeros()` without
  building the plain form; a value with more than `MAX_DIGITS` (10,000) digits in plain form is invalid
  (`validate` false, `valueOfString` / `valueToString` throw `EdmPrimitiveTypeException`). The counting
  rules of the old expression are kept (leading zeros not significant, trailing fraction zeros not
  counted, at least one decimal when there is a fraction).
- Tests: `EdmDecimalTest.hugeExponentIsRejectedWithoutExpansion`, `zerosAreCountedAsBefore`,
  `server-test` `DeserializerRobustnessTest.jsonDecimalWithHugeExponent`.

### C-I1 — Important — quadratic regular expressions for Decimal and Duration (fixed)

- Where: `EdmDecimal.PATTERN` (`0*(\d+?)(?:\.(\d+?)0*)?...`) and `EdmDuration.PATTERN`
  (`\.(?:\d+?)0*`): lazy quantifiers next to `0*` backtrack in O(n²) on long runs of zeros followed by a
  non-matching character.
- Failure: a 200,000-character Decimal string in IEEE754Compatible JSON (or a Duration string) takes
  minutes of CPU per request; Jackson allows strings of 20 MB.
- Fix: unambiguous expressions (`[+-]?(\d+)(?:\.(\d+))?(?:[Ee]([+-]?\d+))?` and `\d+(?:\.\d+)?`); the
  zero counting moved into code.
- Tests: `EdmDecimalTest.longLiteralsAreCheckedInLinearTime`,
  `EdmDurationTest.longFractionIsCheckedInLinearTime` (both timed out before the fix).

### C-I2 — Important — out-of-range dates escape as `IllegalArgumentException` (fixed)

- Where: `EdmDateTimeOffset` (`Timestamp.from`, `toEpochMilli`), `EdmDate`
  (`GregorianCalendar.from`), reached through `AbstractPrimitiveType.valueOfString`.
- Failure: `"PropertyDateTimeOffset":"+999999999-12-31T00:00:00Z"` parses (ISO allows the year) but
  does not fit the default `Timestamp` → `IllegalArgumentException` → 500; `validate` threw instead of
  returning false.
- Fix: `valueOfString` maps `IllegalArgumentException`, `ArithmeticException` and `DateTimeException`
  from any type to `EdmPrimitiveTypeException` ("illegal content"). Whether `Timestamp.from` rejects
  the year depends on the JDK (Java 25 does, Java 21 does not); `Long` (epoch milliseconds) and
  `Calendar` overflow on every JDK.
- Tests: `EdmDateTimeOffsetTest.outOfRangeYearIsAnInvalidLiteral`,
  `EdmDateTest.outOfRangeYearIsAnInvalidLiteral`.

### Checked and clean

- `AbstractEdm`, `EdmEntityContainerImpl`: caches are `ConcurrentHashMap` / `volatile` (hardened
  before 5.0.1); no unsafe lazy `HashMap` on the shared EDM.
- `EdmDouble`/`EdmSingle`: exponents limited to three/two digits in the pattern; `BigDecimal` with a
  large negative exponent converts in constant time; infinite results rejected.
- `EdmInt*`: `Long.parseLong` plus range checks; no overflow.
- Geospatial literals: the URI pattern is unambiguous (separators distinct); JSON GeoJSON collections
  recurse only as deep as Jackson allows.

## D. Client (second pass)

The 2026-12-16 client review covered serialization, the transports, TLS, redirects, timeouts and
headers line by line. A second pass over the fixed code found nothing new. Its deferred items still
stand (D1 unbounded success bodies, D5 OkHttp HTTPS-to-HTTP redirects, D6 no OkHttp call timeout,
D7 XML metadata nesting depth).

## E. Server adapters

- `server-adapter-servlet` and `server-adapter-servlet-javax`: the five shared classes are identical
  after normalising `jakarta.servlet`/`javax.servlet` and the package name (checked with `diff`);
  `OData4HttpHandler` (the `server-core-ext` entry point) exists in the jakarta module only, as intended.
- `server-adapter-quarkus`: reviewed in 5.0.1; debug output is opt-in (`quarkus.odata.debug`) and uses
  `DefaultDebugSupport`, which authorises everyone (see A-I3 and E-D3).
- `server-adapter-netty`: see the deferred items E-D1 and E-D2.

## F. `ext`

- `client-proxy`: Java deserialization of the generated metadata blob goes through an allow-list
  `ObjectInputStream` (`AbstractService.createObjectInputStream`); reflection is limited to generated
  types. Clean.
- `pojogen-maven-plugin`: see F-D1 and F-D2.

## G. Build hygiene

### G-M1 — Minor — stale Vert.x pin (fixed in `build: Quarkus 3.40.2.1`)

The root and three Quarkus parent POMs imported `vertx-stack-depchain` 4.5.30 ahead of the Quarkus
BOM "to fix CVE-2026-1002"; by 3.39.5/3.40.2.1 the BOM manages a newer Vert.x (4.5.34/4.5.36), so the
override had become a downgrade for the build and the tests. Removed; `fit`'s `test-quarkus` profile
also redeclared `quarkus.version` 3.38.1 and now inherits the root value.

### G-M2 — Minor — parallel build race in `server-tecsvc-quarkus` (fixed)

`mvn -T 4 -DskipTests verify` failed in `quarkus:generate-code` because
`server-adapter-quarkus-deployment` was not yet built (the application module had no dependency on it,
so the reactor did not order them). Added a build-order-only `pom`/`test` dependency with all
transitive dependencies excluded.

### G-M3 — Minor — CodeQL workflow on retired action versions (fixed)

`codeql-analysis.yml` used `github/codeql-action@v2` (retired), `checkout@v4`, `setup-java@v3` with
Corretto 17 and a full `install` with tests. Now `codeql-action@v4`, `checkout@v7`, `setup-java@v6`
Temurin 21 and `-DskipTests`.

### G-M4 — Minor — CI token permissions (fixed)

`maven.yml` had no `permissions:` block (the token got the repository default). Now `contents: read`.

### OWASP dependency-check

`-Pbuild.quality` on Java 25 (NVD analyzers): no finding above the threshold. The two existing
suppressions report "zero matches" in 17 of the 24 analysed modules, so they still match elsewhere. The log carries `.NET Assembly Analyzer could not be
initialized` errors (no `dotnet` on the build host); they do not fail the build (G-D3).

## Verification

Full `mvn -B -T 4 verify` on the final branch: Java 25 and Java 21, 4,448 tests, 0 failures
(4,429 before this review). Every new regression test was run against the unfixed code first and
failed (the Atom nesting test only on Java 21, see A-I2).

## Deferred

Minor items, each with the proposed fix:

- **A-D1** `BatchLineReader.updateCurrentCharset`: an unknown `charset` parameter in a part header
  throws `UnsupportedCharsetException`/`IllegalCharsetNameException` (500), and `BatchParser.parse`
  turns any `IOException` into `ODataRuntimeException` (500). Map both to
  `BatchDeserializerException` (400).
- **A-D2** `BatchReferenceRewriter.replaceContentIdReference` replaces every occurrence of
  `/$<id>` in the path, not only the first segment. Replace the prefix only.
- **A-D3** `ServerCoreDebugger` keeps `isDebugMode`, `debugFormat` and the runtime measurements in
  fields of the handler; on a handler shared by concurrent requests one request's debug decision can
  apply to another, and the measurement list grows without bound while debug is on. Extends the
  2026-12-16 request-path D8; needs per-request state (API change).
- **A-D4** `ETagParser` and `PreferParser` use `find()` with expressions that start with `\s*`; a
  header with a long run of internal whitespace costs O(n²) (bounded by the container's header size
  limit, about 64 M steps for 8 KB). Anchor the expressions with `\G`.
- **A-D5** `ODataXmlSerializer` writes control characters (`\u0000`-`\u001F` except tab, CR, LF) that
  XML 1.0 forbids, producing a document no XML client can read. Reject or replace them on output.
- **A-D6** `ODataXmlDeserializer.getReader` uses `XMLInputFactory.newFactory()`; with Woodstox or
  Aalto on the application's class path the parser changes (both disable DTDs with the same
  properties). Consider pinning the JDK implementation and its secure-processing limits explicitly.
- **A-D7** `PreconditionsValidator` follows navigation through `getRelatedBindingTarget`, which is
  null for a containment navigation property, so `If-Match` is never required for a contained entity
  even when its container's entity set requires ETags. Decide how `CustomETagSupport` should address
  contained entities (for example by the containing entity set).
- **B-D1** `MetadataParser.DefaultReferenceResolver` opens `URL.openStream()` with no connect or read
  timeout and for any scheme; a slow reference URL hangs service start-up. Metadata is application
  input, so this is robustness, not a vulnerability. Use a connection with timeouts and allow
  `http`/`https`/class-path only.
- **B-D2** `ServiceDispatcher.execute` routes any path that contains `$entity` anywhere (for example a
  key string) to the `$id` handling. Match the first segment only.
- **B-D3** `ServiceRequest.parseLink` strips the service path with `indexOf`, so a link whose path
  contains the service path later (or not at all) is parsed from the wrong offset. Same family as the
  2026-12-16 request-path D3.
- **C-D1** `EdmDuration` parses its day/hour/minute/second fields with `new BigDecimal(String)` up to
  the body size limit of digits, which is super-linear for very long strings (a 1 MB digit string is
  about a second). `EdmDecimal` is not affected: its 10,000-digit bound (C-C1) is checked on the pattern
  groups before any `BigDecimal` is built. Apply a length bound before `BigDecimal` in `EdmDuration`.
- **C-D2** `EdmDecimal.validatePrecisionAndScale(String, Integer, String)` for `Scale="floating"`
  manipulates the exponent through `String.valueOf(exponents + 95).substring(1)`; the arithmetic is
  hard to follow and not covered for positive exponents above 96. Rewrite against the decimal128
  definition with tests.
- **C-D3** `EdmDecimal.valueToString` checks the plain length only for `BigDecimal` values; `Double`
  and `Float` are bounded by their own range (309 digits), so nothing to do unless new types are added.
- **E-D1** Netty adapter: `X-HTTP-Method`/`X-HTTP-Method-Override` on a non-`POST` request is ignored,
  while the servlet adapters answer 400 since 5.0.1. Align.
- **E-D2** Netty adapter: a missing `contextPath` request parameter is a `NullPointerException` (500)
  and a context path that is not a prefix of the URI gives wrong offsets. Validate at registration.
- **E-D3** `DefaultDebugSupport.isUserAuthorized()` returns true; with debug enabled every caller gets
  stack traces and request echoes. Document loudly or make the Quarkus adapter require an explicit
  authoriser.
- **F-D1** `pojogen-maven-plugin` builds directories and file names from schema namespaces and type
  names of the (possibly remote) metadata without validating them as CSDL identifiers: a namespace
  such as `../../x` writes outside the output directory, and names reach generated Java source
  unescaped. Validate `SimpleIdentifier`/`Namespace` before generating.
- **F-D2** `AbstractService` logs and continues when the metadata blob fails to deserialize, leaving a
  service with `null` metadata that fails later with a less useful error. Fail fast.
- **G-D1** Workflows pin actions by tag, not by commit SHA.
- **G-D2** Several tests bind fixed ports (`ServiceDispatcherTest` 9900, others) and use
  `java.io.tmpdir` as Tomcat's base directory; parallel builds on one machine can collide.
- **G-D3** OWASP runs log `.NET Assembly Analyzer` errors; set `assemblyAnalyzerEnabled=false` in the
  plugin configuration.
- **G-D4** `quarkus.version` drives both the BOM the extensions are built against and the tests; a
  consumer on an older 3.x line is not tested. Consider a CI job that builds the Quarkus modules
  against the oldest supported 3.x BOM.

## Quarkus 4.0.2 trial (not committed)

`quarkus.version` set to 4.0.2 in a scratch copy, Quarkus modules built with `-am` on Java 25:

- All main code compiles: `server-adapter-quarkus` and `client-adapter-quarkus` runtime and
  deployment, and the `server-tecsvc-quarkus` application builds (augmentation succeeds).
- The non-Quarkus modules in the reactor pass their tests against the Quarkus 4 BOM's Jackson/Netty.
- Test compilation fails in both deployment modules: `io.quarkus.test.QuarkusUnitTest` is gone; Quarkus
  4 has `io.quarkus.test.QuarkusExtensionTest` in `quarkus-junit-internal` (was
  `quarkus-junit5-internal`).
- Deprecation warnings: `@Recorder`, `RuntimeValue`, `@Record`/`ExecutionTime` are deprecated in
  favour of the new recorder model (`ODataRecorder`, `ODataClientRecorder`, `ODataClientProcessor`).
- Not exercised: runtime behaviour on Vert.x 5 (the extension tests did not compile), native image.

## Fix wave after the independent review

An independent review of the branch found two Important and nine Minor problems in the fixes above.
All were fixed test-first (the new tests were run against the earlier fixes and failed) unless noted.

- **I1** `EdmDecimal.plainLength` counted zero with a negative scale (`0E999999999`) as a billion
  digits, so `valueToString` rejected a value that `validate` accepted. Zero now has plain length 1
  (`toPlainString()` is `"0"`). Test: `EdmDecimalTest.hugeExponentIsRejectedWithoutExpansion`.
- **I2** `Timestamp.from(instant)` wraps silently on Java 17 and 21 when the epoch milliseconds overflow
  a long, so `Edm.DateTimeOffset` `+999999999-12-31T00:00:00Z` was accepted on those JDKs despite the
  changelog. The Timestamp is now built from `instant.toEpochMilli()` (which throws) plus the nanos.
  Test: `EdmDateTimeOffsetTest.outOfRangeYearIsAnInvalidLiteral` asserts the rejection for the default
  type on every JDK again (commit 38cedebbe had loosened it).
- **M1** The `RuntimeException` safety net of both deserializers also turned `EdmException` and
  `ODataRuntimeException` from a failing EDM provider into a 400. Those now propagate unchanged. Tests:
  `DeserializerRobustnessTest.edmProviderFailurePassesThroughJson` / `...Xml`.
- **M2** The depth limit surfaced as `IO_EXCEPTION`, and on Java 25 the JDK's own limit (100) fired
  first. The bound is now 100 on every JDK, the JDK limit is disabled on the shared factory where
  supported, and the failure is `INVALID_PAYLOAD`. Test: `xmlDeeplyNestedInlineEntities` checks the key.
- **M3** The unknown Content-ID error said "at line '0'". New key `UNKNOWN_CONTENT_ID_REFERENCE`
  ("Content-ID reference '%1$s' not found.", the reference bounded like other echoes).
  `BatchReferenceRewriter.replaceReference` now declares `throws BatchDeserializerException` (noted in
  the changelog). Tests: `BatchReferenceRewriterTest`, and end to end
  `ODataHandlerImplTest.batchChangeSetWithUnknownContentIdReferenceIsBadRequest` (400 for the `$batch`).
- **M4** `$id` paths were decoded twice (`Decoder.decode` then `URI.getPath()`), and `parseLink`
  decoded once more. Both now keep the raw path and query. Test:
  `ServiceDispatcherTest.entityIdKeepsEncodingAndJoinsOptions` (`People('a%2520b')`, `&a=1&b=2`).
- **M5** The 10,000 bound counts the digit characters of the literal including leading zeros. Kept
  (it also bounds the work before `BigDecimal`); the changelog now says so.
- **M6** C-D1 above was out of date (Decimal is bounded before `BigDecimal`); corrected.
- **M7** The 5.0.1 Known entry blamed the 3.39.5 BOM for Vert.x 4.5.30; the BOM managed 4.5.34 /
  Netty 4.1.138, and 4.5.30 came from the removed override. Corrective sentence in the changelog.
- **M8** `escapeHtml` did not escape `"`, and `DebugTabBody` wrote the response content type into
  `src="data:..."` unescaped. Both fixed. Tests: `DebugTabBodyTest.escapeHtmlEscapesQuotes` (and the
  JSON body expectation now shows `&quot;`), `DebugTabRequestTest.htmlEscapesHeaderNames`.
- **M9** Missing tests added: option joining and raw `$id` (above), the fraction-side bound
  (`1E-10000` valid with scale 10,000, `1E-10001` not), header-name escaping, `$batch` end to end, and
  `EdmDurationTest.fractionWithTrailingZerosStillParses` (`PT1.000S`).
- **N1** (re-review) after M4 the link path was raw but `parseLink` searched it for the decoded
  service path, so a service root such as `/my%20svc` was not stripped and valid `$entity` links failed.
  The service path is now raw as well. Test: `server-core-ext` `ServiceRequestParseLinkTest`.
- **Key order** (found by the OFBiz consumer) `EdmEntityTypeImpl` held `keyPropertyRefs` in a
  `ConcurrentHashMap`, so a key declared (productId, purpose, currency, fromDate) was listed in another
  order in `getKeyPropertyRefs()`, `$metadata` and canonical URLs. It is now a synchronized `LinkedHashMap`
  (`getKeyPredicateNames()` was already ordered). `properties` and `navigationProperties` were already
  `LinkedHashMap`. Test: `EdmEntityTypeImplTest.keyKeepsDeclaredOrder` (red before the fix). The fix exposed a latent
  bug in `ParserHelper.parseKeyPredicate`: with a referential constraint on the first declared key
  property, `ESKeyNav(1)/NavPropertyETTwoKeyNavMany('2')` assigned `'2'` to the constrained property
  (it only worked by hash order). Constrained key properties are now skipped when reading the literal;
  covered by the existing `ResourcePathParserTest.referentialConstraints`. When every key property is
  constrained the old lenient behaviour is kept on purpose (`ESKeyNav(1)/NavPropertyETMediaMany(2)`).
  A bare literal with two or more open key properties is rejected with `WRONG_NUMBER_OF_KEY_PROPERTIES`
  (`UnconstrainedPartnerKeyTest`).

After the fix wave: full `mvn -B -T 4 verify` on Java 25 and Java 21, 4,455 tests, 0 failures; after N1, Java 25, 4,456 tests, 0 failures.
