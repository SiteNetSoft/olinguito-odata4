# Review, fixes and first release Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make olinguito-odata4 shippable as (1) an OData 4 server surface inside a `javax.servlet` container (Tomcat 9) and a Quarkus app, and (2) an OData 4 client inside Quarkus apps, with the known defects fixed, every shipped module reviewed line by line, dependencies current, and the first release on Maven Central.

**Architecture:** The core modules (commons, server-api/core/core-ext, client-api/core) have no servlet or framework dependency; the adapters are thin and are where the defects sit. We add a `javax` twin of the servlet adapter as its own module, fix the Quarkus client extension's build-time/runtime config split with the pattern the server extension already uses, harden error paths so no header value or exception message is echoed, and copy the release machinery from `quarkus-topaz`. Review tasks read the request path, the URI parser, the JSON serializer and the client core, each producing a findings file and a fix commit.

**Tech Stack:** Java 17 release level (compiled and tested on 21 and 25), Maven 3.9, Quarkus 3.39.x, Jakarta Servlet 6.1 and javax Servlet 4.0, JUnit 5, embedded Tomcat 10.1 (jakarta) and 9.0 (javax) for tests.

**Spec:** the recon report `RESEARCH-2026-12-16-olinguito-odata4.md` (kept outside this repo; its facts are repeated here where a task needs them). The library's own conformance notes: `docs/superpowers/specs/2026-08-20-conformance-audit.md`.

## Global Constraints

- Build only on the build host, never on the workstation: `mvn -T 4 -B verify` with `JAVA_HOME` pointing at Java 25; run once more on Java 21 before the release task. One heavy job at a time.
- Keep `project.build.release.version` at 17 (`pom.xml:144`): the servlet-javax module must run on Java 17.
- Public repository: no private hostnames, paths or secrets in any file; no AI attribution in commits; commit messages drafted for approval; stage files explicitly.
- Every behaviour change ships with a test in the same commit. No `@Disabled` added; existing `@Disabled` tests are either enabled or deleted with a reason in the commit message.
- Error responses never contain request header values or `Throwable.getMessage()` of unexpected exceptions; they carry an OData error body with a fixed message and a correlation id in the log.
- Do not rename existing artifactIds (consumers would break); fix the README instead.
- Versions: root `pom.xml` is the single place for `jackson.version` (:109), `netty.version` (:99), `tomcat.version` (:134), `quarkus.version` (:135); the two Quarkus sub-parents must inherit, not redeclare, `quarkus.version`.

## Review Focus

1. A `$filter` with 200 nested parentheses or a 1 MB `$filter` string: must return 400 quickly, never a stack overflow or a 500 (Task 8 adds the test around `ExpressionParser.java:205`).
2. A request whose `Host` header is attacker-chosen behind a proxy: `@odata.context` and `nextLink` must use the forwarded host, never reflect the raw header (Task 5).
3. A `RuntimeException` inside a processor under the servlet adapter: client gets an OData 500 body with a fixed message, server log has the stack trace (Task 2).
4. `X-HTTP-Method: patch` (lower case) on a POST: treated as PATCH, not 400 (Task 2).
5. A Quarkus app adds `client-adapter-quarkus` with one named client and no OAuth settings: the app builds, boots, and the injected client sends `Authorization: Bearer …` when an authenticator bean is present (Task 4).

---

### Task 1: Dependency bumps, test-port isolation, CI matrix

**Files:**
- Modify: `pom.xml` (:99 netty, :109 jackson, :134 tomcat, :135 quarkus; `org.json` managed version; jacoco version)
- Modify: `lib/client-adapter-quarkus/pom.xml:46`, `lib/server-adapter-quarkus/pom.xml` (remove the redeclared `quarkus.version`)
- Modify: every `src/test/resources/application.properties` under `lib/*-quarkus*` (add `quarkus.http.test-port=0`)
- Modify: `.github/workflows/maven.yml`
- Test: the whole suite

- [ ] **Step 1:** set `jackson.version` ≥ 2.22.3, `netty.version` ≥ 4.1.137.Final, `tomcat.version` ≥ 10.1.59, `org.json:json` ≥ 20260719, `quarkus.version` = the consumers' platform line (3.39.x, latest patch), jacoco to the newest release that supports Java 25 class files. Check each on Maven Central `maven-metadata.xml` before pinning.
- [ ] **Step 2:** delete `quarkus.version` from both Quarkus sub-parent poms so the root value wins; `mvn help:evaluate -Dexpression=quarkus.version -pl lib/client-adapter-quarkus/runtime` prints the root value.
- [ ] **Step 3:** add `quarkus.http.test-port=0` to the test properties of every Quarkus module (server-adapter-quarkus runtime+deployment, client-adapter-quarkus runtime+deployment, server-tecsvc-quarkus).
- [ ] **Step 4:** `maven.yml`: `actions/setup-java@v4`, matrix `java: [17, 21, 25]`, `mvn -T 4 -B verify`; keep `--fail-at-end`.
- [ ] **Step 5:** on the build host: `mvn -T 4 -B verify` on Java 25 → BUILD SUCCESS, test count ≥ 4,227, 0 failures; then on Java 21 → BUILD SUCCESS (the former port-8081 error is gone).
- [ ] **Step 6:** `mvn -Pbuild.quality verify` on Java 25 → the OWASP check runs and reports no High or Critical on shipped modules (test-scope findings listed in the report, not blocking).
- [ ] **Step 7:** commit `build: Jackson 2.22.3, Netty 4.1.137, Tomcat 10.1.59, Quarkus 3.39.x; test ports isolated; CI on 17/21/25`.

### Task 2: Harden `server-adapter-servlet`

**Files:**
- Modify: `lib/server-adapter-servlet/src/main/java/org/sitenetsoft/olinguito/server/adapter/servlet/ServletODataAdapter.java`
- Test: `lib/server-adapter-servlet/src/test/java/.../servlet/ServletODataAdapterTest.java` (new, mock `HttpServletRequest/Response`, no Tomcat)

**Interfaces:**
- Produces: `ServletODataAdapter` behaviour that Task 3's javax twin copies verbatim apart from imports.

- [ ] **Step 1: failing tests** in `ServletODataAdapterTest`:
  - `unknownMethodIsRejectedWithoutEchoingIt`: method `BREW<script>` → status 405, body is an OData error JSON whose `message` is the fixed text `Unsupported HTTP method` and does not contain `BREW` or `<`.
  - `xHttpMethodOverrideIsCaseInsensitive`: POST with `X-HTTP-Method: patch` → the handler receives `HttpMethod.PATCH`.
  - `xHttpMethodOverrideOnGetIsRejected`: GET with `X-HTTP-Method: DELETE` → 400 with the fixed message `X-HTTP-Method is only allowed with POST`, header value not echoed.
  - `runtimeExceptionBecomesODataServerError`: handler throws `IllegalStateException("secret")` → 500, OData error body with `code` `ServerError` and message `Internal server error`, body does not contain `secret`; one ERROR log line with the stack trace.
  - `ioExceptionIsStillLoggedAndMapped`: regression of the current `IOException` path.
  - `splitCannotChangeAfterFirstRequest`: `setSplit(n)` after `process(...)` throws `IllegalStateException`.
- [ ] **Step 2:** run → fail on the first assertion of each.
- [ ] **Step 3:** implement in `ServletODataAdapter`: lines :93 and :204 use fixed messages; `:198-207` parse the override with `HttpMethod.valueOf(value.trim().toUpperCase(Locale.ROOT))` inside a try/catch → 400 fixed message; `:156-163` catch `RuntimeException` after `IOException` and answer through `ODataExceptionHelper`-style server error; `split` becomes a constructor/builder value frozen by a `volatile boolean started` flag set on the first `process`.
- [ ] **Step 4:** module tests → PASS; `fit` and `server-tecsvc-servlet` suites → PASS (behaviour for valid requests unchanged).
- [ ] **Step 5:** commit `servlet adapter: fixed error messages, case-insensitive X-HTTP-Method, RuntimeException mapped, split frozen after start`.

### Task 3: New module `server-adapter-servlet-javax`

**Files:**
- Create: `lib/server-adapter-servlet-javax/pom.xml` (artifactId `server-adapter-servlet-javax`, `javax.servlet:javax.servlet-api:4.0.1` provided, depends on `odata-server-core`, test dep `org.apache.tomcat.embed:tomcat-embed-core:9.0.x` latest)
- Create: `lib/server-adapter-servlet-javax/src/main/java/org/sitenetsoft/olinguito/server/adapter/servlet/javax/{ServletODataAdapter,ODataServletHandler,ServletHeaderCopier,ServletResponseWriter,ServletDebugModeResolver}.java` — the Task 2 classes with `jakarta.servlet` → `javax.servlet` (no `OData4HttpHandler` twin unless `server-core-ext` is wanted on javax; it is not, for now)
- Modify: `lib/pom.xml` (module list), `README.md` (artifact table), `dist/server-lib/pom.xml` (include the new artifact)
- Test: `lib/server-adapter-servlet-javax/src/test/java/.../javax/{ServletODataAdapterTest,Tomcat9TripPinSmokeTest}.java`

**Interfaces:**
- Produces: `org.sitenetsoft.olinguito.server.adapter.servlet.javax.ServletODataAdapter` with the same public methods as the jakarta one (`process(HttpServletRequest, HttpServletResponse)`, `register(Processor)`, builder options).

- [ ] **Step 1:** copy the six test cases of Task 2 into `ServletODataAdapterTest` (javax mocks); write `Tomcat9TripPinSmokeTest`: boot embedded Tomcat 9 on port 0 with the tecsvc EDM provider and the in-memory tecsvc processors (test-scope dependency on `odata-server-tecsvc`), then `GET /$metadata` → 200 and `application/xml`; `GET /ESAllPrim?$top=2&$filter=PropertyInt16%20gt%200` → 200 with 2 entities; `GET /ESAllPrim?$filter=(((((` → 400.
- [ ] **Step 2:** run → compilation fails (module missing).
- [ ] **Step 3:** create the module; keep the two adapters identical apart from the import lines and the package (a `diff` in the commit message).
- [ ] **Step 4:** `mvn -pl lib/server-adapter-servlet-javax -am verify` → PASS; full build → PASS.
- [ ] **Step 5:** commit `server-adapter-servlet-javax: the servlet adapter for javax.servlet containers (Tomcat 9)`.

### Task 4: Fix `client-adapter-quarkus`

**Files:**
- Modify: `lib/client-adapter-quarkus/deployment/src/main/java/org/sitenetsoft/olinguito/client/adapter/quarkus/deployment/ODataClientProcessor.java` (:91-97, :178)
- Modify: `lib/client-adapter-quarkus/runtime/src/main/java/.../runtime/{ODataClientRecorder,ODataClientsRuntimeConfig,ODataClientsBuildTimeConfig}.java`
- Create: `lib/client-adapter-quarkus/runtime/src/main/java/.../runtime/ODataClientAuthenticator.java` (interface: `Optional<String> bearerToken(String clientName)`)
- Modify: `lib/client-adapter-quarkus/deployment/src/test/java/.../deployment/ODataClientExtensionTest.java` (remove `@Disabled` :32)
- Create: `.../deployment/ODataClientBearerTest.java`

**Interfaces:**
- Produces: config `quarkus.odata-client[.<name>].service-root` is **run time** (`ODataClientsRuntimeConfig`), `enabled` stays build time; a CDI bean implementing `ODataClientAuthenticator` is picked up and its token is sent as `Authorization: Bearer` on every request of that client; the unused `oauth2` group is deleted.

- [ ] **Step 1: failing tests**:
  - `ODataClientExtensionTest` enabled as written: the app builds and boots with one configured client; `@Inject ODataClient` is non-null.
  - `ODataClientBearerTest`: `QuarkusUnitTest` with a WireMock (or `com.sun.net.httpserver`) stub at a runtime-configured `service-root` and an `@ApplicationScoped ODataClientAuthenticator` returning `tok-123`; `client.getRetrieveRequestFactory().getServiceDocumentRequest(uri).execute()` → the stub saw `Authorization: Bearer tok-123`.
  - `serviceRootIsRuntime`: the test sets `quarkus.odata-client.service-root` through a test profile override, not at build time.
- [ ] **Step 2:** run → `ODataClientExtensionTest` fails with "Run time configuration cannot be consumed in Build Steps".
- [ ] **Step 3:** move `ODataClientsRuntimeConfig` into the recorder constructor as `RuntimeValue<…>` (pattern: `lib/server-adapter-quarkus/runtime/.../ODataRecorder.java:50-59`); move `service-root` to the runtime config; delete the `oauth2` group (:117, :153-170); add the authenticator lookup in the recorder (an `HttpClientFactory` decorator adding the header; the user-supplied `HttpClientFactory` bean must no longer silently drop basic-auth/proxy settings → compose instead of replace); remove the phantom reflection entry at `ODataClientProcessor.java:178`.
- [ ] **Step 4:** module tests → PASS; `quarkus-extension.yaml` status stays `preview`.
- [ ] **Step 5:** commit `client-adapter-quarkus: runtime config in the recorder, runtime service-root, bearer authenticator bean; extension boots`.

### Task 5: `server-adapter-quarkus` base URI and error bodies

**Files:**
- Modify: `lib/server-adapter-quarkus/runtime/src/main/java/.../VertxODataHandler.java` (:60-61, :81-86, :159-163, :248-259), `ODataRecorder.java` (:100-105), `ODataServicesRuntimeConfig.java` (:61-62 `debug`)
- Test: `lib/server-adapter-quarkus/deployment/src/test/java/.../ODataExtensionTest.java` (+3 tests; fix the stale Javadoc :27-32), `.../runtime/src/test/.../VertxODataHandlerTest.java`

- [ ] **Step 1: failing tests**: `forwardedHostIsUsedInContextUrl` (request with `X-Forwarded-Host: api.example.test`, `X-Forwarded-Proto: https`, `quarkus.http.proxy.proxy-address-forwarding=true` → `@odata.context` starts with `https://api.example.test/`); `rawHostIsNotReflectedWhenForwardingOff` (no proxy config → base URI uses the server's configured host, not an arbitrary `Host` header); `serverErrorBodyHasNoMessage` (processor throws `IllegalStateException("secret")` → 500 OData JSON, body lacks `secret`); `deleteWithBodyIsReadOrRefused` (DELETE with a body → 400 or the body is passed through; pick 400 and assert it); `debugFlagIsHonoured` (`quarkus.odata.debug=true` + `?odata-debug=json` → debug envelope).
- [ ] **Step 2:** run → fail.
- [ ] **Step 3:** implement: base URI from `RoutingContext.request().scheme()` and `authority()` (which Quarkus rewrites from forwarded headers when enabled) with `quarkus.http.root-path` + service path; fixed 500 messages; DELETE body refused with 400; wire `debug()`.
- [ ] **Step 4:** tests → PASS.
- [ ] **Step 5:** commit `server-adapter-quarkus: forwarded-aware base URI, no exception text in 500s, DELETE body refused, debug flag wired`.

### Task 6: Publishing setup

**Files:**
- Modify: `pom.xml` (parent, `distributionManagement`, `release` profile), `README.md` (artifactIds :21, :31; "OData 4.01" per CLAUDE.md), `dist/*/pom.xml` (zip names `olinguito-odata4-*`)
- Create: `.github/workflows/release.yml`, `bin/release-check.sh` (copied from `quarkus-topaz` and adapted to a multi-module reactor)

- [ ] **Step 1:** replace the `org.apache:apache:30` parent with no parent (copy the plugin management the build still needs: compiler, surefire/failsafe versions, enforcer) or override `distributionManagement` and disable `apache-release`; add `central-publishing-maven-plugin` + `maven-gpg-plugin` in the `release` profile exactly as `quarkus-topaz/pom.xml:129,144-173`.
- [ ] **Step 2:** `release.yml`: on tag `v*` or dispatch; secrets check; Java 25; `mvn -T 4 -B -Prelease deploy`; `USER_MANAGED` publishing. Secrets names only, values live in OpenBao and are mirrored to GitHub by the owner.
- [ ] **Step 3:** `bin/release-check.sh` verifies: version not SNAPSHOT, tag matches, `mvn -Prelease -DskipTests verify` produces `.asc` for every shipped artifact.
- [ ] **Step 4:** `mvn -Prelease -DskipTests -Dgpg.skip verify` → every module in `dist/` and `lib/` produces sources and javadoc jars.
- [ ] **Step 5:** commit `release: own parent, Central Portal publishing profile, release workflow, README artifact names`.

### Task 7: Review — request path and error mapping (`server-core`)

**Files:**
- Read: `lib/server-core/.../RequestUriResolver.java`, `ODataRequestHandlerImpl.java`, `ODataHandlerImpl.java`, `ODataDispatcher.java`, `ContentNegotiator.java`, `ODataExceptionHelper.java` (≈2,200 lines)
- Create: `docs/superpowers/reviews/2026-12-16-server-core-request-path.md` (findings: file:line, severity, what a client can do, fix)
- Modify: whatever the findings require; Test: `lib/server-test/...` for each fix

- [ ] **Step 1:** read every line of the six files against: header/value echo, unbounded loops or allocations driven by request size, content negotiation with hostile `Accept`/`$format`, exception → status mapping for every exception type, `Prefer`/`OData-MaxVersion` handling.
- [ ] **Step 2:** write the findings file; each finding has a test name.
- [ ] **Step 3:** write the failing tests, fix, run `server-test` + `fit` → PASS.
- [ ] **Step 4:** commit `server-core: request path review fixes (<n> findings)` with the findings file.

### Task 8: Review — URI parser and validator (`server-core`)

**Files:**
- Read: `lib/server-core/.../uri/parser/{Parser,ParserHelper,ExpressionParser,SelectParser,ExpandParser}.java`, `search/SearchParser.java`, `uri/validator/UriValidator.java` (≈4,600 lines)
- Create: `docs/superpowers/reviews/2026-12-16-server-core-uri-parser.md`
- Test: `lib/server-core/src/test/.../uri/parser/ParserLimitsTest.java` (new) + fixes' tests

- [ ] **Step 1:** before reading, write `ParserLimitsTest` for Review Focus 1: `$filter` with 200 nested `(` → `UriParserSyntaxException` under 100 ms; a 1 MB `$filter` of `a eq 'x' and ...` → 400 under 1 s; `$expand` with `$levels=max` nested 20 deep → bounded; `$orderby` with 10,000 terms → 400 or bounded. Run → record which fail.
- [ ] **Step 2:** read every line; look for recursion without depth checks beyond `ExpressionParser.java:205`, tokenizer backtracking, `String.format` with user text, case-folding issues, `$search` grammar edge cases, alias (`@p`) resolution loops.
- [ ] **Step 3:** findings file; failing tests; fixes; `server-test` → PASS.
- [ ] **Step 4:** commit `server-core: URI parser review fixes and parser limits (<n> findings)`.

### Task 9: Review — JSON serializer (`server-core`)

**Files:**
- Read: `lib/server-core/.../serializer/json/ODataJsonSerializer.java` (2,087 lines) and its helpers
- Create: `docs/superpowers/reviews/2026-12-16-server-core-json-serializer.md`
- Test: `lib/server-core/src/test/.../serializer/json/*` additions

- [ ] **Step 1:** read every line against: `$select`/`$expand` shape correctness for nested complex and collection types, `@odata.context` building from the base URI (must use the request's resolved base, never a raw header), `nextLink` encoding of `$skiptoken`, stream/media properties, null handling for every primitive kind, IEEE754-compatible numbers, count with `$top=0`.
- [ ] **Step 2:** findings file; tests; fixes; `server-test` → PASS.
- [ ] **Step 3:** commit `server-core: JSON serializer review fixes (<n> findings)`.

### Task 10: Review — client core and transports

**Files:**
- Read: `lib/client-core/.../ODataClientFactory.java`, `ODataClientImpl.java`, `EdmEnabledODataClientImpl.java`, `communication/request/AbstractODataRequest.java`, `serialization/JsonDeserializer.java`, `lib/client-adapter-apache/**` (≈2,200 lines), `lib/client-adapter-quarkus/**` after Task 4
- Create: `docs/superpowers/reviews/2026-12-16-client.md`
- Test: `lib/client-core/src/test/...` additions; `client-adapter-apache` tests

- [ ] **Step 1:** read against: response size limits, redirect handling (must not forward `Authorization` across hosts), TLS defaults (no hostname-verification switch left on), timeouts set by default, `client.properties` duplication between client-core and client-adapter-apache (one wins; make it one file), `Class.forName` in `withOkHttp` (:145-163) guarded, error body parsing with hostile JSON (depth, size).
- [ ] **Step 2:** findings file; tests; fixes; `client-core` + adapters → PASS.
- [ ] **Step 3:** commit `client: review fixes (<n> findings)`.

### Task 11: Native image smoke on `server-tecsvc-quarkus`

**Files:**
- Modify: `lib/server-tecsvc-quarkus/pom.xml` (`native` profile args), `.github/workflows/maven.yml` (optional manual native job)
- Create: `lib/server-tecsvc-quarkus/src/test/java/.../TechnicalServiceNativeIT.java` (`@QuarkusIntegrationTest` over the existing 7 tests)

- [ ] **Step 1:** on the build host only: `mvn -pl lib/server-tecsvc-quarkus -am -Pnative -Dquarkus.native.additional-build-args=-J-XX:TieredStopAtLevel=1,--parallelism=8 verify` → records pass/fail and missing-reflection errors.
- [ ] **Step 2:** add the missing `reflect-config.json` entries or `@RegisterForReflection` until the 7 IT tests pass natively; the `ODataClientProcessor` phantom entry is gone (Task 4).
- [ ] **Step 3:** CI: a `workflow_dispatch` native job (not on every push).
- [ ] **Step 4:** commit `native: tecsvc-quarkus builds and passes its integration tests as a native image`.

### Task 12: Version, changelog, release `5.0.1`

**Files:**
- Modify: `pom.xml` and all module poms (`5.0.1`), `CHANGELOG.md` (new or updated), `README.md`
- Tag: `v5.0.1` (owner runs the release: Central Portal and GPG secrets are the owner's step)

- [ ] **Step 1:** `mvn versions:set -DnewVersion=5.0.1 -DgenerateBackupPoms=false`; changelog lists Tasks 1–11 with the findings counts.
- [ ] **Step 2:** full build on Java 25 and Java 21 on the build host → both BUILD SUCCESS, 0 failures; `bin/release-check.sh` → OK.
- [ ] **Step 3:** commit `release 5.0.1`; the owner tags and runs the workflow; after publication `mvn dependency:get -Dartifact=org.sitenetsoft.olinguito:odata-server-core:5.0.1` resolves from Central.
- [ ] **Step 4:** `mvn versions:set -DnewVersion=5.0.2-SNAPSHOT`; commit `next development version`.
