# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## Unreleased

### Security

- `Edm.Decimal`: a short literal with a huge exponent (`1E999999999`) was expanded to its plain form
  (a billion digits) to check precision and scale, which exhausted the heap. Reachable through a JSON
  or XML request body, a Decimal key predicate or function parameter, and in IEEE754Compatible mode a
  JSON string. The digits are now counted without building the plain form. A literal with more than
  10,000 digit characters (leading zeros included) or a value with more than 10,000 digits in plain
  form is rejected (`validate` is false, `valueOfString` and `valueToString` throw
  `EdmPrimitiveTypeException`); zero (`0E999999999`) is written as `0`.
- `Edm.Decimal` and `Edm.Duration`: the literal checks used regular expressions that backtracked in
  quadratic time on long runs of zeros (for example a 1 MB JSON string for a Decimal in
  IEEE754Compatible mode). Both expressions are now linear.
- Debug output (`odata-debug=html`, only when debug support is enabled): the URI tab wrote request
  text (filter and search literals, custom query option names) into the HTML page without escaping,
  a reflected cross-site scripting hole. All request text on the HTML debug page is now escaped,
  including request header names, double quotes and the response content type in the image tag.
- XML (Atom) request bodies: inline entities and complex values nested deeper than the stack allowed
  ended in `StackOverflowError` on Java 17 and 21. Elements may now be nested 100 levels deep on every
  JDK (the JDK parser's own default since Java 24, which the deserializer now replaces with its own
  check); deeper bodies are 400 with `INVALID_PAYLOAD`. The shared XML input factory sets
  `jdk.xml.maxElementDepth=0` where the StAX implementation supports it; the deserializer's own limit of
  100 always applies.

### Fixed

- `EdmEntityTypeImpl`: a composite key was kept in a `ConcurrentHashMap`, so `getKeyPropertyRefs()` did not follow the order of the `PropertyRef` elements in the CSDL; it now keeps the declared order. URLs the library builds were already ordered (they use `getKeyPredicateNames()`). Affected were the `<Key>` order in `$metadata`, consumers of `getKeyPropertyRefs()` (application URL builders, pojogen-generated key classes: regenerated clients show a field-order diff), and the parser's bare-literal key assignment, which now goes to the single key property not covered by a referential constraint, whatever the declaration order.
- Request bodies that are malformed in structure (an Atom link without `rel`, an unknown navigation
  link title, an `m:ref` without `id`, an invalid `xml:base`, an empty body, a 4.01 JSON delta entry
  without `@id`, ...) were 500 (a `NullPointerException` or `IllegalArgumentException`); they are now
  400, most with the new `DeserializerException.MessageKeys.INVALID_PAYLOAD` (an unknown navigation
  link title uses `NAVIGATION_PROPERTY_NOT_FOUND`; XML that is not well-formed keeps `IO_EXCEPTION`).
  `EdmException` and `ODataRuntimeException` from the EDM provider are not converted: they still
  propagate as server errors.
- Primitive values that match the literal syntax but do not fit the Java type (for example the year
  `+999999999` for `Edm.Date` or `Edm.DateTimeOffset`) were 500; `valueOfString` now throws
  `EdmPrimitiveTypeException` and `validate` returns false. `Edm.DateTimeOffset` values outside the
  range of epoch milliseconds are rejected for `Timestamp` on every JDK (`Timestamp.from` wrapped them
  silently on Java 17 and 21).
- A change-set part that refers to an unknown Content-ID (`$7/...`) was 500; it is now 400
  (`BatchDeserializerException` with the new key `UNKNOWN_CONTENT_ID_REFERENCE`). API change:
  `BatchReferenceRewriter.replaceReference` now declares `throws BatchDeserializerException`.
- `server-core-ext` (`ServiceDispatcher`): `$entity` without `$id`, an invalid `$id` and an `$id` that
  names `$metadata` or another non-entity resource were 500; they are now 400. With two or more query
  options besides `$id`, the options after the first were glued on with a second `?`. The `$id` value
  is decoded once only, so an encoded `%` in a key (`People('a%2520b')` in the query) is kept.
  Links are resolved against the raw service path, so a service root with an encoded character
  (`/my%20svc`) no longer makes `$entity` and binding links fail.
- `server-core-ext`: the streams of referenced and core vocabulary documents are closed after reading.
- The XML deserializer configures its shared `XMLInputFactory` once instead of on every call.

### Changed

- Quarkus 3.40.2.1 (was 3.39.5). The root `pom.xml` is the only place that sets `quarkus.version`;
  the `fit` module's `test-quarkus` profile no longer pins its own (older) version.
- The build no longer imports `vertx-stack-depchain` 4.5.30 ahead of the Quarkus BOM. That override
  was added for an older Quarkus and by now pinned an older Vert.x than the BOM; the Quarkus modules
  get Vert.x and Netty from the Quarkus BOM again.
- `server-tecsvc-quarkus` declares a build-order-only dependency on `server-adapter-quarkus-deployment`,
  so a parallel build (`-T`) no longer fails when the Quarkus build runs before that module.
- CI: the CodeQL workflow uses `github/codeql-action@v4` (v2 is retired) on Temurin 21 without
  running the tests; the main workflow's token is read-only.

### Known

- With Quarkus 3.40.2.1 the Quarkus modules resolve Netty 4.1.140.Final and Vert.x 4.5.36. OWASP
  dependency-check (NVD) reports no open advisory for them; the Netty 4.1.136 / Vert.x 4.5.30 entry
  under 5.0.1 is resolved. Correction to that entry: the 3.39.5 BOM itself managed Netty 4.1.138 and
  Vert.x 4.5.34; the older Vert.x 4.5.30 came from this project's own override, now removed. The
  consuming application's Quarkus BOM still decides.

## 5.0.1 - 2026-12-24

The first release after a line-by-line review of the server request path, the URI parser, the JSON
serializer and the client. The review findings are in `docs/superpowers/reviews/`: request path
7 Important and 11 Minor, URI parser 1 Critical, 7 Important and 10 Minor, JSON serializer 7 Important
and 6 Minor, client 9 Important and 9 Minor. Items that were deferred are listed in those files.

### Security

- Error bodies never echo header values or exception text, in the servlet, javax servlet and Quarkus
  adapters and in server-core. Unexpected 500 causes are logged through the core `System.Logger`
  instead.
- The Quarkus adapter trusts the forwarded host only when both
  `quarkus.http.proxy.proxy-address-forwarding` and `quarkus.http.proxy.enable-forwarded-host` are true.
  When they are not both true, `@odata.context`, `@odata.nextLink` and the other absolute URLs are
  built from the local socket address (for example `http://10.0.0.5:8080/...`), not from the `Host`
  header. See the deployment note below.
- Client: the NTLM credentials of `NTLMAuthHttpClientFactory` (Apache) are offered only to the
  request's own origin.
- The Quarkus OData routes use the Quarkus body handler and therefore honour
  `quarkus.http.limits.max-body-size`. The `tecsvc-quarkus` demo sets `max-body-size=100K`.
- Parser limits: nesting depth 128 (shared across nested parsers), 5,000 operators per expression, 1,000
  list items, an alias chain of 32 and 256 alias expansions per request, and at most 100 characters of a
  token echoed in a message. Very large but otherwise valid requests now get 400.
- Client: the bearer token is sent only to the service-root origin (an `Authorization` header set by the
  caller wins); header values containing CR or LF are rejected; error response bodies are capped at
  1 MiB; the Apache connect timeout is 30 seconds (was 3 minutes) and the socket timeout 180 seconds.
- `OkHttpNTLMAuthClientFactory` is deprecated: it installed a JVM-wide `java.net.Authenticator`.
- Dependencies: Jackson 2.23.1, Netty 4.1.142 (non-Quarkus modules), Tomcat 10.1.63 (Tomcat 9 for the
  javax tests), Quarkus 3.39.5, org.json 20261213, JaCoCo 0.8.16, Apache HttpClient 5.6.6 (fixes
  CVE-2026-71290) with HttpCore 5.4.4, OkHttp 5.5.1.

### Changed

- `client-adapter-quarkus`: `service-root` is run-time configuration; the `oauth2` group is removed;
  `enabled` is build-time only. The `EdmEnabledODataClient` bean always exists for an enabled client and
  throws on first use when `service-root` is missing. The bearer authenticator and basic authentication
  are mutually exclusive, and misconfiguration fails at startup. Named clients are discovered from
  build-time property names, so a client configured only through environment variables or a profile gets
  no bean.
- Error messages for header-derived error keys now use fixed text, and the version error reads
  "Only OData versions '4.0' and '4.01' are supported."
- Core-produced 405 responses carry an `Allow` header (the adapters' 405 for an unknown HTTP method
  does not yet).
- The `server-core-ext` error path (`ErrorHandler`, used by `ServiceDispatcher` and the servlet
  `OData4HttpHandler`) logs the cause of a 5xx other than 501 at ERROR through `System.Logger` and
  never echoes exception text, including when the error processor itself fails.
- Quarkus server: a `DELETE` with a request body is 400. `quarkus.odata.debug` is honoured. A 500
  from the core, including a deliberate `ODataApplicationException` with status 500, is sent with the
  fixed server-error body; its message is not shown to the client.
- Servlet adapters (`jakarta` and `javax`): `X-HTTP-Method` or `X-HTTP-Method-Override` on a request
  that is not a `POST` is 400 (it used to be ignored). `setSplit` after the first request throws
  `IllegalStateException`.
- Client: custom header names must be RFC 9110 tokens, otherwise `IllegalArgumentException`.
  `EdmEnabledODataClient` request checking matches the service root only at a path-segment boundary,
  so URIs that used to pass (for example `/odata2/...` against the root `/odata`) may now throw.
  The asynchronous `get()` waits up to the response timeout instead of returning early.
- `PUT`, `PATCH` and `POST` with `?$select&$format` are now 400.
- Expanded entities carry their own entity-set id. `$ref` payloads carry only `@odata.id` (plus type and
  annotations). `deltaLink` appears only on the last page.
- `NO_CONTEXT_URL` is thrown synchronously from the streamed serializer methods, and streamed-serializer
  errors are logged.
- Client: the media format and the value format are separate settings; there is a single
  `client.properties`, in `client-adapter-apache`.

### Added

- `server-adapter-servlet-javax`: servlet adapter for `javax.servlet` containers (Tomcat 9).
- `ODataClientAuthenticator`: bearer-token bean for the Quarkus client adapter. Its
  `appliesTo(clientName)` method (default `true`) limits it to some clients, so bearer clients and
  basic-auth clients can live in one application.
- `ParserLimits`: the URI parser limits.
- `LoggingErrorProcessor` for the Quarkus adapter.
- Release tooling: release workflow, `bin/release-check.sh` and `docs/RELEASING.md`; a dispatch-only
  native CI job; a CI matrix on Java 17, 21 and 25.

### Fixed

- `$entity?$id=$entity` recursion; `OData-Version: ;` returning 500; `Accept: ,` crashing; the error
  format being taken from another request on a shared handler; POST, PUT and PATCH hanging on the
  Quarkus adapter.
- NaN and INF serialized as invalid JSON; numeric type definitions serialized as strings; `#null` types.
- The URI parser, JSON serializer and client findings not listed above (see the review files).

### Deployment note

Behind a gateway or reverse proxy, set `quarkus.http.proxy.proxy-address-forwarding=true`,
`quarkus.http.proxy.enable-forwarded-host=true` and `quarkus.http.proxy.trusted-proxies` (the
gateway's addresses). Otherwise the absolute URLs in responses point at the service's local address.

### Known

- Contained entities at `odata.metadata=full` currently get `@odata.id: null`.
- The Quarkus 3.39.5 BOM pins Netty 4.1.136 and Vert.x 4.5.30, which carry open advisories. The
  extensions do not override them: the consuming application's Quarkus BOM decides.
- OWASP dependency-check (NVD only) is otherwise clean. `dependency-check-suppressions.xml` records two
  false positives (CVE-2023-1932 on the Quarkus SPI jar, and CVE-2026-53914, a Kotlin Gradle build cache
  issue, on `kotlin-stdlib` pulled in by OkHttp).
