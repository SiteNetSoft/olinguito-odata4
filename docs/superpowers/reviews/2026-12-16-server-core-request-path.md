# server-core request path review (2026-12-16)

Scope: a line-by-line security and robustness review of the request path in `lib/server-core`,
assuming the library sits behind an API gateway and serves hostile clients.

Files read in full (package `org.sitenetsoft.olinguito.server.core`): `RequestUriResolver.java`,
`ODataRequestHandlerImpl.java`, `ODataHandlerImpl.java`, `ODataDispatcher.java`,
`ContentNegotiator.java`, `ODataExceptionHelper.java`. Followed where the request path leads:
`ContentType`, `AcceptType`, `AcceptCharset`, `TypeUtil` (commons-api), `ODataServiceVersion`,
`prefer/PreferParser`, `prefer/PreferencesImpl`, `RequestMethodResolver`, `batchhandler/BatchHandler`
(Prefer handling only), the `$entity` branch of `uri/parser/Parser`, `DefaultProcessor.processError`
and `server-core-exceptions-i18n.properties`.

Line numbers refer to the code before the fixes (commit `e416d5423`).

Summary: 0 Critical, 7 Important (all fixed), 11 Minor (3 fixed, 8 deferred). I7, M3 and D8 and the
second half of I2 were found in the first review round of these fixes.

## Findings

### I1 — Important — unexpected exception text in the 500 body, cause not logged (fixed)

- Where: `ODataExceptionHelper.java:158-171` (`createServerErrorObject(Exception)` and
  `basicServerError` copy `e.getMessage()` into the error), `ODataHandlerImpl.java:529-554`
  (`handleException` has no logger).
- What a client can do: any request that reaches a processor bug, an EDM provider failure or a
  `RuntimeException` gets the exception's own text back (internal identifiers, SQL fragments, class
  names, and — through `NumberFormatException` and similar — request values). The operator sees
  nothing in the log.
- Fix: unexpected exceptions get the fixed message `An internal server error occurred.`; the exception
  stays attached to the `ODataServerError` only. `ODataApplicationException` and
  `ODataLibraryException` keep their own (translated) messages, also when they arrive through the
  generic `createServerErrorObject(Exception)` entry, which now dispatches to the specific overloads.
  `ODataHandlerImpl` logs every error response with status >= 500 (except 501) at ERROR with the
  throwable through `System.Logger` (server-core has no SLF4J dependency; `System.Logger` is what the
  module already uses in `DebugResponseHelperImpl`, so no dependency was added). Client errors and
  501 are logged at DEBUG only, so a client cannot flood the log.
- Tests: `ODataHandlerImplTest.unexpectedExceptionMessageIsNotInTheBodyAndIsLogged` (server-test),
  `ExceptionHelperTest.withRuntimeException`, `ExceptionHelperTest.withRuntimeExceptionAndText`,
  `ExceptionHelperTest.genericEntryKeepsLibraryAndApplicationMessages` (server-core).

### I2 — Important — non-numeric `OData-Version` / `OData-MaxVersion` is a 500 that echoes the header (fixed)

- Where: `ODataHandlerImpl.java:705-718` calling `ODataServiceVersion.isValidODataVersion` /
  `isValidMaxODataVersion`, which run `Double.parseDouble` on the raw header.
- What a client can do: `OData-Version: abc` throws `NumberFormatException`, caught as an unexpected
  exception: 500 with body `For input string: "abc"` — a client fault reported as a server fault, and
  the header value reflected into the body. With I1's logging it would also let any client write
  ERROR log lines at will.
  A value of only separators (`;`, `;;`) failed differently: `extractDataServiceVersionString` took
  element 0 of an empty `split(";")` — `ArrayIndexOutOfBoundsException`, also a 500.
- Fix: `ODataServiceVersion.extractDataServiceVersionString` returns `""` for an empty split, and
  `validateODataVersion` treats any `RuntimeException` from the version check as an unsupported
  version: 400 with the fixed message, reworded to `Only OData version '4.0' is supported.` (its only
  parameter is the supported version, never the requested one).
- Tests: `ODataHandlerImplTest.nonNumericODataVersionIsBadRequestWithoutEcho`,
  `ODataHandlerImplTest.nonNumericODataMaxVersionIsBadRequestWithoutEcho`,
  `ODataHandlerImplTest.odataVersionOfOnlySeparatorsIsBadRequest` (both headers, `;` and `;;`).

### I3 — Important — header and `$format` values reflected into error bodies (fixed)

- Where: `ContentNegotiator.java:108-138` (`$format`), `:146-155` (`Accept`, whole joined header at
  `:155`), `:190-196` (`Accept-Charset`), `:246-252` (charset parameter of `Accept`), `:283-284`
  (request `Content-Type`); `ODataDispatcher.java:755-756` (`Content-Type`); messages in
  `server-core-exceptions-i18n.properties` with a `'%1$s'` placeholder for those keys, plus
  `ODataHandlerException.AMBIGUOUS_XHTTP_METHOD` / `INVALID_HTTP_METHOD` (`X-HTTP-Method`,
  `X-HTTP-Method-Override` and the raw method, thrown by `RequestMethodResolver` and the netty
  adapter) and `UriParserSyntaxException.WRONG_VALUE_FOR_SYSTEM_QUERY_OPTION_FORMAT` (`$format`).
- What a client can do: put arbitrary text (markup, script, phishing copy) in a header and have the
  service return it inside its own error document — reflected content under the service's origin,
  and a way to probe intermediaries that log or render error bodies.
- Fix: the messages of these keys are fixed text without placeholders, and the call sites in
  `ContentNegotiator` / `ODataDispatcher` no longer pass the values. The values still appear in the
  developer message (`getMessage()`), which only reaches the log. Prefer echo was checked and left:
  `INVALID_PREFER_HEADER` is only raised when the value equals `return=minimal` or
  `return=representation` exactly, so it can never carry client-chosen text.
- Tests: `TranslatedExceptionSubclassesTest.headerDerivedMessagesDoNotEchoTheirParameters`
  (server-core), `ODataHandlerImplTest.unsupportedAcceptHeaderIsNotEchoed`,
  `malformedAcceptHeaderIsNotEchoed`, `acceptHeaderCharsetIsNotEchoed`, `acceptCharsetHeaderIsNotEchoed`,
  `formatOptionIsNotEchoed`, `requestContentTypeIsNotEchoed` (server-test); the 19 message assertions
  in `fit/.../AcceptHeaderAcceptCharsetHeaderITCase` now expect the fixed text and assert the header
  value is absent.

### I4 — Important — `Accept: ,` is a 500 and escapes the error handler (fixed)

- Where: `AcceptType.create` (commons-api, `AcceptType.java:148-150`) — `",".split(",")` is empty, so
  `exceptionList.get(0)` throws `IndexOutOfBoundsException`; reached from
  `ContentNegotiator.java:143` and again from `ODataHandlerImpl.java:541-549`, which only caught the
  two negotiator exceptions.
- What a client can do: one header of only commas turns any request into an
  `IndexOutOfBoundsException`; the error handler re-negotiates with the same header, fails the same
  way, and the exception leaves `ODataHandlerImpl.process` entirely, so no OData error response is
  produced (the adapter's last-resort handler answers).
- Fix: `AcceptType.create` throws `IllegalArgumentException` when no media range is left (a 400 via the
  existing mapping), and the error-format negotiation in `handleException` falls back to JSON on any
  `RuntimeException`, so an error is always answered.
- Tests: `AcceptTypeTest.onlySeparatorsIsIllegal` (commons-api),
  `ODataHandlerImplTest.acceptHeaderOfOnlySeparatorsIsBadRequest` (server-test).

### I5 — Important — `$entity?$id=$entity` recurses until `StackOverflowError`; `$id=$metadata` is a 500 (fixed)

- Where: `uri/parser/Parser.java:193-229` re-parses `"/" + $id` with the same query (which still holds
  the `$id`), and `ODataDispatcher.java:149-150` indexes the last resource part of an `entityId`
  request without checking there is one.
- What a client can do: `GET $entity?$id=$entity` (also `$id=%2524entity`, decoded twice) recurses
  without bound; the `StackOverflowError` is an `Error`, so it passes every `catch (Exception)` in the
  handler and reaches the container. `$id=$metadata`, `$id=$batch` and similar give an `entityId` with
  no resource parts: `IndexOutOfBoundsException`, 500.
- Fix: the parser that resolves an `$id` is marked; a nested `$entity` in it is rejected, and the
  resolved path must be a resource path with at least one segment. Both are 400
  (`UriParserSemanticException.ONLY_FOR_ENTITY_TYPES`). The change is outside the six files (the
  parser is Task 8's file); it is a five-line guard plus one helper.
- Tests: `ODataHandlerImplTest.entityIdReferringToEntityIdIsBadRequest`,
  `ODataHandlerImplTest.entityIdNotNamingAnEntityIsBadRequest`.

### I7 — Important — absolute `$id` stripped at the wrong offset, bare service root is a 500 (fixed)

- Where: `uri/parser/Parser.java:198-206` — an absolute `$id` is accepted when it merely *contains* the
  decoded service root, and then `substring(baseUri.length() + 1)` is taken from the start of the value.
- What a client can do: `$entity?$id=<service root>` (exactly) cuts past the end of the value —
  `StringIndexOutOfBoundsException`, 500 and an ERROR log line on demand. A value in which the service
  root appears later (`http://other.example/x/<service root>/ESAllPrim(0)`) is cut at an offset unrelated
  to where the root occurs, so the entity resolved is whatever happens to follow.
- Fix: the service root followed by `/` must be a prefix of the value; anything else (the bare root,
  another host, the root later in the value) is the existing `NOT_IMPLEMENTED_SYSTEM_QUERY_OPTION`
  error, 400. A root that already ends in `/` is not doubled.
- Test: `ODataHandlerImplTest.absoluteEntityIdMustBeBelowTheServiceRoot` (bare root and root-later
  are 400; a proper absolute id below the root still reaches the processor).

### I6 — Important — the error format can come from another request (fixed)

- Where: `ODataHandlerImpl.java:114, 222, 542` — the parsed `UriInfo` is kept in an instance field and
  `handleException` negotiates the error format from it. The class is documented as not thread-safe,
  but `ODataRequestHandlerImpl` wraps one instance and the Quarkus adapter registers a single
  `ODataRequestHandler` for all requests.
- What a client can do: on a shared handler, a request whose own URI fails to parse is answered in the
  `$format` of whatever request ran before (or concurrently) — a client can make other clients' errors
  come back as XML; sequentially, a stale `$format` leaks into the next request's error.
- Fix: the parsed `UriInfo` is passed per call (`processCatching` holds it in a local reference; the
  asynchronous path passes its own). `handleException` uses only that, or the request's raw query when
  parsing failed. The public `handleException(request, response, error, exception)` (used by the
  netty adapter) no longer reads the field either. `getUriInfo()` is unchanged for callers.
- Test: `ODataHandlerImplTest.errorFormatIsNotTakenFromAnEarlierRequest`.

### M1 — Minor — 405 responses carry no `Allow` header (fixed)

- Where: `ODataDispatcher.java:736-739` (`throwMethodNotAllowed`) and every caller;
  `ODataHandlerImpl.java:616-619` (`$query` with a method other than POST).
- What a client can do: nothing harmful; RFC 9110 section 15.5.6 requires `Allow` on a 405 and
  clients cannot discover the supported methods.
- Fix: `ODataHandlerException.setAllowedMethods(...)` records the methods; each 405 site passes the
  set its branch supports (metadata/service GET, HEAD; batch and actions POST; functions and `$count`
  GET; entity collections GET, POST; entities GET, PUT, PATCH, DELETE; singletons GET, PUT, PATCH;
  properties, values, media and references per branch); `handleException` writes `Allow` after the
  error processor ran. This exceeds the ~10-line guideline for Minor fixes, but every edit is a
  one-line argument list and the behaviour of valid requests is unchanged.
- Test: `ODataHandlerImplTest.methodNotAllowedCarriesAllowHeader`.

### M2 — Minor — an unparseable media `Content-Type` reaches the processor as `null` (fixed)

- Where: `ODataDispatcher.java:388, 509, 587` (`ContentType.parse` returns `null` for garbage).
- What a client can do: send `Content-Type: x` on a media create/update or an `Edm.Stream` property
  write; the processor gets a `null` request format, and processors that dereference it fail with a
  500.
- Fix: a present but unparseable header is a 400 (`INVALID_CONTENT_TYPE`, fixed message); an absent
  header is still passed as `null`, as before.
- Test: `ODataHandlerImplTest.unparseableMediaContentTypeIsBadRequest`.

### M3 — Minor — 500s logged twice on Quarkus (fixed)

- Where: `server-adapter-quarkus` `LoggingErrorProcessor` logged every 500's cause at ERROR; since I1
  the core does as well.
- Fix: the adapter logs at DEBUG; its Javadoc no longer claims that an application `DefaultProcessor`
  subclass brings back message-in-body 500s (the core masks unexpected-exception messages itself now).
- Test: the existing `ODataErrorLogTest.maskedServerErrorIsLoggedWithItsCause` (Quarkus deployment
  module) asserts exactly one ERROR record with the cause — now the core's.

### D1 — Minor — every `SerializerException` maps to 400 (deferred)

- Where: `ODataExceptionHelper.java:119-123` and `:141-147`.
- What a client can do: nothing directly; server-side serialization faults (`IO_EXCEPTION`,
  `MISSING_PROPERTY`, `NULL_INPUT`, `WRONG_PROPERTY_VALUE` …) are reported as client errors, so 5xx
  monitoring misses them and the client is told it erred.
- Why deferred: upstream behaviour pinned by `ExceptionHelperTest.serializerExceptionMustLeadToBadRequest`
  and possibly relied on by fit tests; a per-key split needs its own review of which keys a client can
  provoke.
- Note: because these are 4xx, I1's logging records them at DEBUG only, so a genuine server-side
  serialization fault leaves no ERROR line until this mapping is split.

### D2 — Minor — unsupported request `Content-Type` is 406, a misconfigured content-type list is 406 (deferred)

- Where: `ContentNegotiator.checkSupport` (`:275-285`) raises `ContentNegotiatorException`, which
  `ODataExceptionHelper.java:82-87` maps to 406 Not Acceptable; RFC 9110 calls for 415 Unsupported
  Media Type. `NO_CONTENT_TYPE_SUPPORTED` (a `CustomContentTypeSupport` returning an empty list, a
  server fault) is also 406.
- Why deferred: both are still 4xx for client faults; the mapping is pinned by
  `ExceptionHelperTest.contentNegotiatorExceptionMustLeadToNotAcceptable` and fit expectations.

### D3 — Minor — service path not found in the raw URL gives garbage offsets (deferred)

- Where: `RequestUriResolver.java:50, 54, 58` add the prefix length to `indexOf(...)` without checking
  for `-1`.
- What a client can do: percent-encode a character of the servlet or context path (the container
  matches the decoded path, the resolver searches the raw URL); the OData path and the service
  resolution URI are cut at a wrong offset. Observed outcome is a 404/400 from the parser, no crash
  (the raw URL is never shorter than the decoded prefix), but a multi-tenant application that routes
  on `rawServiceResolutionUri` should not trust it for such requests.
- Why deferred: the right behaviour (decode-aware match or reject) needs a decision across the four
  adapters that call the resolver.

### D4 — Minor — request bodies read fully into memory (deferred)

- Where: `ODataHandlerImpl.java:698` (`$query` body), `:491` (body copy for asynchronous processing),
  `:376-378` (streamed async result materialized).
- What a client can do: send a large body; the core reads it without a limit of its own.
- Why deferred: request size limits belong to the adapter or container (the Quarkus adapter enforces
  `quarkus.http.limits.max-body-size`; servlet containers have their own); deserializers read whole
  bodies as well.

### D5 — Minor — path and query values echoed by parser messages (deferred)

- Where: URI parser and validator messages (`UriParserSemanticException`, `UriValidationException`,
  `UriParserSyntaxException` keys with `'%1$s'`), and `ODataHandlerImpl.java:524`, which names the
  requested `$schemaversion` in its 404.
- Why deferred: these are URL values, not headers, serialized JSON/XML-escaped; the `$schemaversion`
  echo is a recorded design decision pinned by `fit/.../SchemaVersionITCase`. The parser messages are
  Task 8's review; a single policy for URL-value echo should be set there.

### D6 — Minor — an `ErrorProcessor` that throws escapes `process()` (deferred)

- Where: `ODataHandlerImpl.java:551`.
- What a client can do: only with a faulty application `ErrorProcessor`; the adapter's last-resort
  handler then answers. `DefaultProcessor.processError` already catches everything.

### D7 — Minor — fallback `$format` lookup is a raw substring search (deferred)

- Where: `ODataHandlerImpl.java:565-589` (`getFormatOption` when the URI did not parse) finds
  `$format=` anywhere in the raw query, including inside another option's value.
- What a client can do: choose the representation of its own error response only; no effect on other
  requests after I6.

### D8 — Minor — shared debug state on the handler (deferred)

- Where: `ODataHandlerImpl` fields `uriInfo` and `lastThrownException`, written by every request and
  exposed through `getUriInfo()` / `getLastThrownException()`.
- What a client can do: nothing in the core request path after I6 (the error format no longer reads
  them). A caller that feeds these getters into debug output on a shared handler (the Quarkus adapter
  registers one handler for all requests) can show one request's URI or exception to another client
  when debug output is enabled.
- Why deferred: public API used by tests and adapters; debug output is opt-in. Removing or making them
  per-request needs an API decision.

## Checked and found clean

- Header echo, `OData-Version` / `OData-MaxVersion`: the error message names only the supported
  version (`4.0`), never the header (beyond I2's 500 paths, now fixed).
- Header echo, `Prefer`: only the two constant values can be echoed (see I3).
- Header echo, `If-Match` / `If-None-Match`: only checked for presence in `ODataDispatcher`; no value
  reaches a message.
- Header echo, response headers: `Location` of the status monitor is the request URI the client sent
  (no CR/LF possible after HTTP parsing); `Preference-Applied`, `OData-Version`, `Retry-After`,
  `AsyncResult` are built from constants or service values.
- Unbounded loops, header counts: `ContentNegotiator` joins repeated `Accept`/`Accept-Charset`
  headers once and does O(ranges × supported types) work; header size is bounded by the
  container/gateway.
- Unbounded loops, `Prefer` parsing: `PreferParser` regexes have no nested ambiguous quantifiers
  (every repetition consumes a `,` or `;`; quoted-string classes are disjoint), so no catastrophic
  backtracking; malformed values are ignored, `odata.maxpagesize`/`wait` use `Integer.parseInt` with
  a `NumberFormatException` catch, `odata.callback` catches `URI.create` failures.
- Unbounded loops, content-type parameters: `TypeUtil.parseParameters` and `CHARSET_PATTERN` are
  linear; no backtracking-prone pattern.
- Batch boundaries: `ODataDispatcher` only routes `$batch` (POST only) to `BatchHandler`; boundary and
  multipart parsing are outside this request-path review (batch parser).
- Content negotiation, quality values: `AcceptType` validates `q` against a pattern before
  `Float.parseFloat`; malformed `q` is a 400.
- Content negotiation, wildcards: `*/*`, `type/*` and bare `*` are matched by `AcceptType.matches`;
  `*/subtype` is rejected as 400.
- Content negotiation, charset: only `utf-8`/`utf8`/`*` accepted; anything else 406 or 400, no
  exception escapes (after I3/I4).
- Content negotiation, very long lists: linear, bounded by header size.
- Exception mapping, URI parser/validator: 404 for unknown resources/properties, 501 for
  not-implemented, 400 otherwise; `$format` syntax 406.
- Exception mapping, `ODataHandlerException`: every message key has an explicit 4xx/5xx mapping
  (501 for missing processor/functionality is a server capability answer).
- Exception mapping, `PreconditionException`: 428 missing header, 412 failed, `INVALID_URI` 500 (a
  server-side ETag configuration fault).
- Exception mapping, `DeserializerException` / `BatchDeserializerException`: 400.
- Exception mapping, `ODataApplicationException`: the application's status and message are kept, as
  intended.
- `$entity` branch of the parser: only after I5 and I7 (it was not clean — recursion and wrong-offset
  stripping); the remaining paths parse `$id` with a fresh, flagged parser.
- `NullPointerException` / `ClassCastException` paths in `ODataDispatcher`: the casts on the previous
  segment (`$ref`, `$value`, `$count`) and on navigation types rely on `UriValidator` guarantees,
  which hold; `getUnboundFunctions().get(0)` relies on the parser having resolved an overload. A
  `null` method gives `"null"` in the developer message, no NPE.
- `Prefer: return=…` on GET/DELETE: rejected with 400 by exact match (upstream behaviour, kept);
  `respond-async` honoured only when an `AsyncSupport` is registered.
- `odata.maxpagesize`, `odata.continue-on-error`: parsed in `PreferencesImpl` without exceptions;
  applied by processors/batch facade, not in this path.
- `OData-MaxVersion` comparison: numeric `>= 4.0`, `NaN` rejected; `Infinity` accepted, harmless.
- Method dispatch: actions only POST, functions and `$count` only GET, `$metadata`/service document
  GET/HEAD, `$batch` POST; DELETE on a singleton or on a navigation to a singleton is 405; the
  processor interface is chosen from the last segment kind and the EDM return type.
- Processor selection: `register` prepends, `selectProcessor` returns the first match, the
  `DefaultProcessor` registered in the constructor is the fallback — an application processor always
  wins over the default, as intended.
- `ODataRequestHandlerImpl`: a thin delegate; `setSplit` is a no-op (the split is applied by the
  adapters through `RequestUriResolver`).
- `RequestUriResolver` scheme/host collision (OLINGO-1163/1422): the search starts after the
  authority, as intended.
