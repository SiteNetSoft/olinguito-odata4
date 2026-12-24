# server-core JSON serializer review (2026-12-16)

Scope: a line-by-line correctness and robustness review of the JSON response serializer, read with
the consumers in mind: services and web front-ends that parse these payloads with an ordinary JSON
parser and rely on their shape as OData JSON Format 4.0/4.01 describes it.

Files read in full (package `org.sitenetsoft.olinguito.server.core.serializer.json`):
`ODataJsonSerializer.java`, `ODataJsonInstanceAnnotationSerializer.java`, `ODataErrorSerializer.java`,
`ServiceDocumentJsonSerializer.java`. Skimmed for the same defect classes: `JsonDeltaSerializer.java`,
`JsonDeltaSerializerWithNavigations.java`, `EdmAssistedJsonSerializer.java`,
`MetadataDocumentJsonSerializer.java`. Followed where the data leads: `AbstractODataSerializer`,
`serializer/utils/ContextURLBuilder`, `ContextURLHelper`, `ContentTypeHelper`, `ExpandSelectHelper`,
`ODataWritableContent` (the streamed results), `uri/UriHelperImpl` (key predicates of computed ids),
`commons-core` `Encoder`, `EdmDouble`/`EdmSingle`, `EdmTypeDefinitionImpl`, `ODataExceptionHelper`
(what a client sees of a `SerializerException`), and the tecsvc `ServerSidePagingHandler` (the
reference for how next links are built).

Line numbers refer to the code before the fixes (commit `526682c89`).

Summary: 0 Critical, 7 Important (all fixed), 6 Minor (fixed), 10 deferred, 7 notes.

The method: `ODataJsonSerializerReviewTest` (server-test, next to the existing serializer suites) was
written first and run against the unchanged code; 17 of its 18 cases failed, each for the reason in
its finding (log `olinguito-task9-red2.log`). Every payload in it is parsed with Jackson's duplicate-key
detection on, so what the test sees is what a client's JSON parser sees. The 18th case (a cyclic
in-memory graph of entities without ids) passed before and after: it guards the cycle detection that
I3 reworks. `ServerErrorSerializerTest` (server-core) got one case for M5. A 19th review case was
added for the EdmAssisted half of M1 and checked RED against the old class
(`olinguito-task9-edmassisted-red.log`).

## Important

### I1 — `NaN`, `INF` and `-INF` written as bare tokens: the whole payload is invalid JSON

- Where: `ODataJsonSerializer.java:1567` (`writePrimitiveValue`), and the same line in
  `ODataJsonInstanceAnnotationSerializer.java:207`, `EdmAssistedJsonSerializer.java:342`,
  `JsonDeltaSerializer.java:407`, `JsonDeltaSerializerWithNavigations.java:474`.
- What a client sees: `EdmDouble`/`EdmSingle.valueToString` return `NaN`, `INF`, `-INF`, and
  `JsonGenerator.writeNumber(String)` writes its argument raw, so one special value in one row
  produced `"PropertyDouble":NaN` - a parse error for the entire response (Jackson: "Non-standard
  token 'NaN'"; `JSON.parse` in a browser fails the same way). [OData-JSON] section 7.1: these values
  are represented as the strings `"NaN"`, `"INF"` and `"-INF"`.
- Fix: one package helper `ODataJsonSerializer.writeNumber(JsonGenerator, String)` writes the three
  special values as strings and every other literal as a number; all five writers use it.
- Tests: `ODataJsonSerializerReviewTest.doubleAndSingleSpecialValuesAreJsonStrings`,
  `doubleSpecialValueInInstanceAnnotationIsJsonString`,
  `doubleSpecialValueInEdmAssistedSerializerIsJsonString`,
  `doubleSpecialValueInDeltaSerializersIsJsonString` (4.0 and 4.01 delta serializers).

### I2 — Type definitions with a numeric or Boolean underlying type written as JSON strings

- Where: `ODataJsonSerializer.java:1556-1569`.
- What a client sees: the number/Boolean decision compared the property's type by identity with the
  `EdmPrimitiveTypeFactory` singletons; a type definition (`EdmTypeDefinitionImpl`) never matches, so
  a `TypeDefinition` over `Edm.Int32` was written as `"5"` and one over `Edm.Boolean` as `"true"`. A
  typed client reading a number gets a string. [OData-JSON] section 7.1 / [OData-CSDL] section 11: a
  type definition is represented as its underlying primitive type. (tecsvc only defines a String type
  definition, which is why the suites never noticed.)
- Fix: the decision uses the underlying type of a type definition; `IEEE754Compatible=true` therefore
  applies to an `Edm.Int64`/`Edm.Decimal` underlying type as well.
- Test: `ODataJsonSerializerReviewTest.typeDefinitionValuesAreWrittenAsTheirUnderlyingType`.

### I3 — Expanded entities without an id were given the parent's entity set name

- Where: `ODataJsonSerializer.java:563` (`getEntityId`), `:1063`, `:1077`
  (`writeExpandedNavigationProperty` passes the parent's `name` down), `:597` (cycle detection keyed
  on that id).
- What a client sees: for an entity the application built without an id, the serializer computes
  `name(key)` from the context URL's entity set - and kept using the *top-level* name (or, below a
  complex property, the complex property's name) for every expanded level. With `$expand` on
  `ESAllPrim(7)/NavPropertyETTwoPrimOne` the expanded `ETTwoPrim` entity with key 7 got the id
  `ESAllPrim(7)`, i.e. the parent's id. Consequences: at metadata=full a wrong `@odata.id` and wrong
  navigation links; at any metadata level the cycle detection saw the parent's id again and wrote the
  expanded entity as a bare `{"@odata.id":"ESAllPrim(7)"}` reference instead of the entity - a silent
  data loss in the payload; and the wrong id was stored into the application's `Entity` object
  (`setId`). Related: a context URL that names only an entity type (a function returning
  `Collection(NS.ET)` without an entity set) produced ids such as `olingo.odata.test1.ETTwoPrim(3)`.
- Fix: the expanded entities' id base is the navigation property binding target of the parent's
  entity set or singleton ([OData-CSDL] section 13.4, `getRelatedBindingTarget`), or none when it
  cannot be resolved (containment, a derived-type binding path, a parent that is a complex property);
  an entity without id and without resolvable target stays without id (`@odata.id: null` at
  metadata=full, as for any transient entity, [OData-JSON] section 4.5.8). A type-name context gives
  no id base. Cycle detection uses the id; an entity without an id is checked by object identity, so a
  cyclic in-memory graph is still cut off while two distinct id-less entities with the same type and
  key (recursive containment, `Folder(1)/Sub(1)/Sub(1)`) are both written. (The first version of this
  fix keyed id-less entities on type and key predicate; the review round showed that this drops the
  grandchild in the containment case and replaced it with identity.)
- Tests: `ODataJsonSerializerReviewTest.expandedEntityWithoutIdIsNotMistakenForItsParent`,
  `entityTypedContextDoesNotProduceTypeNameIds`, `idlessEntitiesAreCycleCheckedByIdentityNotByTypeAndKey`
  (no ids, no binding: a same-type same-key grandchild is written, a genuine self-cycle is cut), guard
  `cyclicExpandOfEntitiesWithoutIdsIsStillDetected` (entities given ids through bindings).

### I4 — metadata=full wrote `"@odata.type":"#null"`

- Where: `ODataJsonSerializer.java:634`.
- What a client sees: the type control information was built from `entity.getType()`, which is null
  for an entity built without a type name (the type is then the declared one, see
  `resolveEntityType`), so every such entity carried `"@odata.type":"#null"` at metadata=full. A
  client that dispatches on `@odata.type` fails to resolve the type.
- Fix: written from the resolved type's qualified name ([OData-JSON] section 4.5.3).
- Test: `ODataJsonSerializerReviewTest.fullMetadataTypeOfAnEntityWithoutTypeNameIsTheDeclaredType`.

### I5 — metadata=full entity instance annotations wrote a second `@odata.type` member

- Where: `ODataJsonInstanceAnnotationSerializer.java:73`.
- What a client sees: for each instance annotation on an entity the annotation's type was written as
  a bare `"@odata.type"` member of the entity object, so the object had two `@odata.type` members and
  a parser that keeps the last one saw the entity's type as `#Boolean` (or whatever the annotation's
  type was); a strict parser rejected the payload ("Duplicate field '@odata.type'").
- Fix: the annotation's type goes into `"@Term@odata.type"` ([OData-JSON] section 20, control
  information annotating an annotation).
- Test: `ODataJsonSerializerReviewTest.fullMetadataEntityAnnotationTypeDoesNotReplaceTheEntityType`.

### I6 — Streamed results: computed properties missing, late context-URL failure, silent errors

- Where: `ODataJsonSerializer.java:322`, `:368`, `:375` (streamed entry points), `:325-362`
  (`entityCollectionIntoStream`), `:397`, `:444` (property streaming); `ODataWritableContent.java:106`.
- What a client sees:
  - `entityCollectionIntoStream` never set the `$compute` property names (`entityCollection` and
    `entity` do, `:276`, `:484`), so a streamed collection of a closed type dropped every `$compute`
    result that the buffered form writes.
  - A missing context URL (`NO_CONTEXT_URL`) was detected only inside `ODataContent.write`, after the
    handler had sent `200`; the exception was then swallowed and the client received `200` with an
    empty body.
  - Any serializer error inside `write` without a registered `ODataContentWriteErrorCallback` was
    swallowed without a trace on the server.
  - The `JsonGenerator` of the streamed paths was not closed on an exception.
- Fix: `entityCollectionIntoStream` sets the computed names; `entityCollectionStreamed`,
  `primitiveCollectionStreamed` and `complexCollectionStreamed` check the context URL up front, so the
  exception reaches the handler before anything is sent; `ODataWritableContent` logs an unhandled
  streamed serializer error at ERROR (System.Logger, as `ODataHandlerImpl` does); the three streamed
  writers close their generator on every path through a stream that is cut off first on failure, so
  closing neither completes the JSON (the in-stream error must leave the payload malformed,
  [OData-Protocol] section 9.4) nor writes the buffered remainder, nor closes the response for a
  registered callback (the existing `ODataJsonSerializerv01Test.entityCollectionStreamedWithError`
  pins that the callback still writes on a clean channel).
- Tests: `ODataJsonSerializerReviewTest.streamedCollectionWritesComputedProperties`,
  `streamedResultsWithoutContextUrlFailBeforeAnythingIsSent`, `streamedErrorWithoutCallbackIsLogged`.

### I7 — `WRONG_PROPERTY_VALUE` / `WRONG_PRIMITIVE_VALUE` echoed stored values to the client

- Where: `server-core-exceptions-i18n.properties:161-163`; reached from `ODataJsonSerializer.java:854`,
  `:1323`, `:1408`, `:1419`, `:1762` and the XML, delta, EdmAssisted and fixed-format serializers.
- What a client sees: `ODataExceptionHelper` maps every `SerializerException` to `400` with its
  translated message, and these two messages quoted the offending value: a stored value that violates
  the property's facets (too long, wrong type) went to the client verbatim and unbounded - "The value
  'hunter2-…' is not valid for property 'Secret'." The value is data the client may not be allowed to
  read (it may sit in a column that `$select` would never expose), and its size is unbounded.
- Fix: the message texts no longer quote the value ("The value of property '%1$s' is not valid.");
  the value stays the exception's second message parameter for the application. The three
  `entityWrongData` tests that pinned the echoed value (`ODataJsonSerializerTest`,
  `ODataJsonSerializerv01Test`, `ODataXmlSerializerTest`) now pin its absence. Behaviour change for
  the changelog.
- Test: `ODataJsonSerializerReviewTest.wrongPropertyValueMessageDoesNotEchoTheValue`.

## Minor (fixed)

### M1 — Delta link written next to a next link

- Where: `ODataJsonSerializer.java:2037` (`writeNextLink` set its own parameter, so the caller's
  `pagination` flag stayed false) and `:305`; `EdmAssistedJsonSerializer.java:155`.
- What a client sees: a page that is not the last one carried both `@odata.nextLink` and
  `@odata.deltaLink`; a client may take the delta link and stop paging. [OData-JSON] section 4.5.6
  and [OData-Protocol] section 11.3: the delta link is returned on the last page.
- Fix: `writeNextLink` returns whether it wrote a next link (as the delta serializers' version does);
  EdmAssisted writes the delta link only without a next link.
- Tests: `ODataJsonSerializerReviewTest.deltaLinkIsNotWrittenNextToANextLink`,
  `edmAssistedDeltaLinkIsNotWrittenNextToANextLink`.

### M2 — Null and mistyped items of a complex collection

- Where: `ODataJsonSerializer.java:1453-1457` (`writeComplexCollectionElement`).
- What a client sees: a `null` item (legal in a collection of a nullable complex type, [OData-JSON]
  section 7.3) was a `NullPointerException` and a `500`; an item whose type name is unknown was a
  `NullPointerException`; an item typed with an unrelated complex type was written with that type's
  shape.
- Fix: `null` is written as `null`; the item type goes through `resolveComplexType` like a single
  complex value (`UNKNOWN_TYPE` / `WRONG_BASE_TYPE`); a non-`ComplexValue` item is
  `INCONSISTENT_PROPERTY_TYPE`.
- Test: `ODataJsonSerializerReviewTest.complexCollectionWithNullElementAndBadTypeNames`.

### M3 — Entity references carried `@odata.etag` and media control information

- Where: `ODataJsonSerializer.java:607-623`.
- What a client sees: `$ref` responses and cycle-cut references contained `@odata.etag`,
  `@odata.mediaEtag`, `@odata.mediaContentType` and media links. [OData-JSON] section 14: an entity
  reference contains the id and no other control information.
- Fix: those members are written for entities only, not for references.
- Test: `ODataJsonSerializerReviewTest.entityReferenceCarriesNoEtagOrMediaControlInformation`.

### M4 — `@odata.mediaReadLink` not ASCII-encoded

- Where: `ODataJsonSerializer.java:618` used `URI.toString()`; every other link uses `toASCIIString()`.
- What a client sees: a media source URI with non-ASCII characters was written as an IRI
  (`/päth`) instead of a URI (`/p%C3%A4th`).
- Fix: `toASCIIString()`.
- Test: `ODataJsonSerializerReviewTest.mediaReadLinkIsAsciiEncoded`.

### M5 — Error document: nested objects lost their name; non-JSON values failed the error response

- Where: `ODataErrorSerializer.java:79`, `:81`.
- What a client sees: an additional property whose value is a `Map` (an `innererror` object) was
  flattened into the error object without its name; any value other than a string, number or Boolean
  (`Instant`, say) threw `IllegalStateException` ("No ObjectCodec defined") while the error response
  itself was being written. A list of plain values was a `ClassCastException`.
- Fix: nested maps are written as named objects; non-JSON values as their string form; list items
  that are not maps as plain values.
- Test: `ServerErrorSerializerTest.nestedAdditionalPropertyObjectKeepsItsName`.

### M6 — Generators not closed on exception paths of buffered results

- Where: `ODataJsonSerializer.java:1784` (`complex`), `JsonDeltaSerializer.java:101`.
- Effect: a buffered generator left open on an exception holds only memory buffers (the result is
  discarded), so nothing reaches a client; fixed for consistency with every other entry point.
- Fix: try-with-resources. No behaviour change, so no new test; covered by the existing `complex` and
  delta suites.

## Deferred

- D1 — `writeExpandedStreamProperty` (`ODataJsonSerializer.java:996-1032`, 4.01 only) dereferences
  the property, its `Link` and the inline entity without checks (`NullPointerException` for a null
  nullable stream property) and writes the Base64-decoded bytes as a JSON string. Its intended
  semantics (OLINGO "expand a stream property") are unclear; left as is, 4.01 `$expand` on a stream
  property is rare.
- D2 — The XML serializer has the same id computation as I3 (`ODataXmlSerializer.java:490`): expanded
  entities without an id get the parent's entity set name. Outside this task's file set; same fix
  applies.
- D3 — `ServiceDocumentJsonSerializer.writeServiceDocument` (`:73`) opens the `value` array and the
  document object and never closes them; the generator's auto-close completes them. Harmless today.
- D4 — The tecsvc `ServerSidePagingHandler.createNextLink` removes an old skiptoken with
  `(\$|%24)skiptoken=.+&?`, which also drops every query option after it. Test-service code, not the
  library; worth fixing before anyone copies it.
- D5 — 4.01 spelling of the format parameters (`metadata=`, `streaming=` without the `odata.` prefix)
  is not recognised by `ContentTypeHelper`/content negotiation; a 4.01 client asking for
  `metadata=none` gets minimal metadata. Content negotiation, not the serializer.

- D6 — Contained entities expanded at metadata=full now get `@odata.id: null` (a containment
  navigation property has no binding target, I3). Their correct id is `Parent(key)/Nav(key)`, built
  from the parent's id ([OData-JSON] section 4.5.8, [OData-URL] section 4.3.2); before I3 they got a
  wrong `ParentSet(key)` id. Changelog note: such entities lose their (wrong) id until this is built.
- D7 — `name` in `writeNavigationProperties`/`writeExpandedNavigationProperty` doubles as the id base
  and as `resourceName` for `ExpandSelectHelper.getExpandItemBasedOnType` (below a complex property
  it is the complex property's name). It should be split into two parameters; that changes protected
  signatures, so it is left for a later API pass.
- D8 — The XML serializer's `*Streamed` methods still detect a missing context URL only inside
  `write` (I6 fixed the JSON ones).
- D9 — I2 (type definitions written as their underlying type) is fixed only in
  `ODataJsonSerializer.writePrimitiveValue`; the instance-annotation, delta and EdmAssisted writers
  still compare by identity. Their type-definition values are rarer (annotations and EdmAssisted take
  primitive type names; delta properties do go through the EDM).
- D10 — `relatedBindingTargetName` looks the parent up in the default entity container only; a
  binding target in another container (a qualified target path) resolves to no id base.

## Notes (checked, no change)

- N1 `nextLink` and `$skiptoken`: the serializer never builds a next link. It writes the
  application's `URI` with `toASCIIString()`, which only escapes non-ASCII characters - no
  re-encoding of `%XX`, so no double encoding - and a `URI` object cannot carry an unescaped space or
  quote. Escaping a token and keeping the other query options is the application's job when it builds
  the `URI` (see D4 for the test service's version). The inline-collection next link is keyed by
  `navigationLink.getTitle()`, which always equals the property name because links are looked up by
  title.
- N2 `@odata.context`: built only by `ContextURLBuilder` from the `ContextURL` the processor passes
  (its `serviceRoot` is the request's resolved base URI); no header or static host reaches it. Entity
  set, singleton and derived type names are percent-encoded; key paths come from
  `ContextURLHelper.buildKeyPredicate`, which encodes them. 4.01 serializers write `@context` through
  `Constantsv01`. metadata=none writes no context.
- N3 `@odata.id`/`editLink`/navigation links computed from keys go through
  `UriHelperImpl.buildKeyPredicate`: `toUriLiteral` (quotes doubled) then `Encoder.encode`
  (percent-encoding of everything but unreserved characters and `'`). No unescaped key data reaches a
  link. Links supplied by the application (`getEditLink`, `getSelfLink`, media edit links) are
  written as given.
- N4 `$levels`/`$expand` recursion follows only the inline data the application attached; the
  serializer adds no depth of its own. Cycles are cut by id or by type and key (I3); an application
  that attaches a cyclic graph of keyless entities would still recurse (Task 8 D5 pointed here; the
  bound belongs to whoever builds the graph).
- N5 `@odata.count`: written from the collection's count whenever `$count=true`, independent of
  `$top` (so `$top=0&$count=true` gives the count and an empty `value`); a `null` count is omitted;
  `$expand=Nav/$count` without inline data writes `0`. Under `IEEE754Compatible=true` the count is a
  string ([OData-JSON] section 4.5.5: `Edm.Int64`).
- N6 Partial writes: every buffered entry point writes into a `CircleStreamBuffer` and returns it only
  on success; an exception propagates to the handler, which maps it, and the buffer is discarded - no
  half-written body with `200`. Only the streamed results (I6) can fail after the status is sent.
- N7 IEEE754Compatible: `Edm.Int64` and `Edm.Decimal` are strings, everything else unchanged, per
  [OData-JSON] section 4.4 / 7.1. `null` of every primitive kind (Binary, Decimal, Duration, Date,
  TimeOfDay, DateTimeOffset, geo, enum, type definition) is written as JSON `null` (geo through
  `writeGeoValue`, the others through `valueToString` returning `null`).

## Clean checklist

- `$select` inside complex and complex-collection properties: selected paths reduced per level,
  dynamic properties filtered the same way; `$expand` with nested `$select` passes the inner select;
  navigation links at metadata=full only (computed at minimal), association links when supplied.
- `@odata.type` for derived entity and complex types at minimal, for every structured value at full;
  collection types as `#Collection(...)`; dynamic properties annotated unless JSON-native.
- Stream properties: media control information at minimal when the link is not the computed one,
  always at full, never at none.
- No `toString()`/`String.format` of request data in serializer error messages; data values no longer
  reach client messages (I7).
- Every `JsonGenerator` in the package is closed on every path (try-with-resources, or the
  cut-off close of the streamed writers).
- Versions, dependencies: none added.
