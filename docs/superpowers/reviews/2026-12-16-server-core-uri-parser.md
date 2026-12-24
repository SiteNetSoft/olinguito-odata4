# server-core URI parser and validator review (2026-12-16)

Scope: a line-by-line robustness review of the URI parser that every `$filter`, `$expand`, `$orderby`,
`$select`, `$search`, `$apply`, `$compute` and alias value of a hostile client reaches, assuming the
library sits behind an API gateway and serves untrusted clients.

Files read in full (package `org.sitenetsoft.olinguito.server.core.uri`): `parser/Parser.java`,
`parser/ParserHelper.java`, `parser/ExpressionParser.java`, `parser/SelectParser.java`,
`parser/ExpandParser.java`, `parser/SearchParser.java` (the `UriTokenizer`-based parser of nested
`$search`), `parser/search/SearchParser.java` and `parser/search/SearchTokenizer.java` (top-level
`$search`), `validator/UriValidator.java`. Followed where the input leads: `UriTokenizer` (literal
scanners, keyword matching), `UriDecoder`, `ResourcePathParser` (segment and key parsing),
`ApplyParser`, `ComputeParser`, `OrderByParser`, `FilterParser`, the exception classes and their
message keys in `server-core-exceptions-i18n.properties`, and `SystemQueryOptionKind` (server-api).

Line numbers refer to the code before the fixes (commit `87fc7bde3`).

Summary: 1 Critical, 7 Important (all fixed), 10 Minor (4 fixed, 6 deferred). C1 was completed and
M1 extended to `$compute` in the first review round of these fixes; D6 was recorded then.

The method: `ParserLimitsTest` (server-core) was written first, from the brief's list of hostile
inputs plus the recursion sites found while reading, and run against the unchanged code; 20 of its
34 cases failed (13 `StackOverflowError`s, 2 `NullPointerException`s, 1 hang, 4 without a limit). The
review round added six cases, five of which failed against the first version of the fixes.

## Limits

All limits are constants in one class, `uri/parser/ParserLimits.java`, which replaces the former
private `ExpressionParser.MAX_EXPRESSION_DEPTH`. They are not configurable in this release: the
`Parser` entry point has no setter for comparable knobs (its only setter, `setKeyAsSegment`, is a URL
convention switch), so a setter would be new API; it can be added later without changing defaults.

| Constant | Default | Covers | Reason for the default |
|---|---|---|---|
| `MAX_NESTING_DEPTH` | 128 | One nesting depth shared by every recursive construct of one outermost parse: parentheses, eq/ne chains, member-path segments, function parameters, lambda predicates, `$count(...)` options, alias values, nested `$expand`/`$select`, `$apply` transformations, inline aggregates, `$search` groups; also JSON and geo-collection literal nesting inside the tokenizer | The existing expression limit; real requests stay below 20. 128 levels keep the Java stack well under 1 MB. |
| `MAX_OPERATORS` | 5,000 | Binary and unary operators of one expression or `$search`, alias values and nested expressions included | A generated `or` chain filling an 8 kB URL (a UI multi-select) has about 1,500 operators. The chains are parsed iteratively; the limit bounds the depth of the left-deep trees that application visitors walk recursively, and 5,000 levels fit a thread's stack. |
| `MAX_LIST_ITEMS` | 1,000 | Items of one `$orderby`, `$select`, `$expand` or `$compute` list | No real type has 1,000 properties or navigation properties. |
| `MAX_ALIAS_DEPTH` | 32 | Length of an alias chain (`@a=@b&@b=@c...`) | Real requests use one level, rarely two. |
| `MAX_ALIAS_EXPANSIONS` | 256 | Alias-value parses per request | A value is parsed once per request, alias name, expected type and referring type, so repeated references are free; 256 distinct parses cover any real request. |
| `MAX_ECHO_LENGTH` | 100 | Length of each request-derived parameter quoted in an error message | Enough for any identifier, qualified name or literal worth quoting. |

The nesting depth, operator and alias budgets are kept per thread for the duration of one outermost
parse (the parsers of the nested constructs create one another, often through static helpers, so no
object is shared between them). `Parser.parseUri` opens that outermost scope for the whole request,
so the alias budgets and the parsed alias values are per request; each expression (`$filter`, one
`$orderby` term, one `$compute` item, a nested `$filter`) and each `$search` restarts the operator
budget, which its nested expressions and alias values share. The state mirrors the Java call stack: every level is entered and
left in `try`/`finally`, and the thread-local is removed when the outermost level is left, normally
or by an exception (`ParserLimitsTest.limitsAreReleasedAfterARejectedParseOnTheSameThread`).
Behaviour change: the 128 levels are now shared, so a `$filter` nested three `$expand` levels deep
has fewer levels left (the request and each enclosing construct use one each).
A request beyond a limit gets 400 with the new message key `LIMIT_EXCEEDED`
(`UriParserSyntaxException` and `SearchParserException`): "The URI exceeds the parser limit for the
nesting depth (128)."

## ParserLimitsTest results

Before: commit `87fc7bde3` with only the test added. After: this change. Every case asserts the
outcome (a 400-class `UriParserException`/`UriValidationException`, or a parse result where the
request is legitimate), a time limit (250 ms or 1 s, measured after a JIT warm-up) and an error
message of at most 1,000 characters.

| Case | Before | After |
|---|---|---|
| `filterWith200NestedParenthesesIsRejectedQuickly` | pass (400) | pass (400) |
| `filterOfOneMegabyteIsRejectedWithinOneSecond` | FAIL: 1 MB `and` chain parsed (a tree of about 77,000 operators) | pass (400, operator limit) |
| `filterWithLongEqualityChainIsRejectedQuickly` (`1 eq 1 eq ...`) | FAIL: `StackOverflowError` | pass (400) |
| `filterWithLongNavigationPathIsRejectedQuickly` (`NavOne/NavOne/...`) | FAIL: `StackOverflowError` | pass (400) |
| `filterWithNestedFunctionParametersIsRejectedQuickly` | FAIL: `StackOverflowError` | pass (400) |
| `filterWithNestedLambdasIsRejectedQuickly` | pass (400) | pass (400) |
| `filterWithNestedCountOptionsIsRejectedQuickly` (`$count($filter=...)`) | FAIL: `StackOverflowError` | pass (400) |
| `filterWithDeeplyNestedJsonArrayIsRejectedQuickly` | FAIL: `StackOverflowError` (tokenizer) | pass (400) |
| `filterWithDeeplyNestedGeoCollectionIsRejectedQuickly` | FAIL: `StackOverflowError` (tokenizer) | pass (400) |
| `filterWithLongInListIsBounded` (10,000 values) | pass (parsed) | pass (parsed) |
| `filterWithRealisticOrChainIsAccepted` (300 `or` terms) | pass (parsed) | pass (parsed) |
| `filterWithGeneratedOrChainOf1500OperatorsIsAccepted` (review round) | first fix round: FAIL, 400 at 1,000 operators | pass (parsed) |
| `filterWithHundredNestedParenthesesIsAccepted` | pass (parsed) | pass (parsed) |
| `aliasCycleIsBounded` (`@a=@b&@b=@a`) | pass | pass |
| `aliasSelfReferenceIsBounded` (`@a=@a`) | pass | pass |
| `longAliasChainIsRejectedQuickly` (10,000 aliases) | FAIL: `StackOverflowError` | pass (400) |
| `exponentialAliasFanOutIsParsedOnceQuickly` (30 aliases, each `@n add @n`) | FAIL: still running when stopped after 22 s (2^30 parses) | pass (parsed: 31 parses); first fix round: 400 |
| `orderByListOfFanOutAliasesIsBounded` (1,000 `@a0` terms, 2^7 fan-out to a 4 kB literal; added in the review round) | first fix round: FAIL, 595 ms (255 parses per term, budget restarted per term) | pass (parsed: 8 parses) |
| `orderByOfManyDistinctAliasesExhaustsTheRequestBudget` (300 distinct aliases; review round) | first fix round: FAIL, parsed | pass (400) |
| `repeatedAliasInModerateOrderByParses` (review round) | pass | pass |
| `shortAliasChainIsAccepted` | pass (parsed) | pass (parsed) |
| `orderByWith10000TermsIsRejectedQuickly` | FAIL: parsed | pass (400) |
| `selectWith10000ItemsIsRejectedQuickly` | FAIL: parsed | pass (400) |
| `expandWith10000ItemsIsRejectedQuickly` | FAIL: parsed | pass (400) |
| `expandWithLevelsMaxNested20DeepIsAccepted` | pass (parsed) | pass (parsed) |
| `deeplyNestedExpandIsRejectedQuickly` (10,000 levels) | FAIL: `StackOverflowError` | pass (400) |
| `computeWith10000ItemsIsRejectedQuickly` (review round) | FAIL: parsed | pass (400) |
| `computeWithDeeplyNestedExpressionIsRejectedQuickly` | pass (400) | pass (400) |
| `applyWithDeeplyNestedConcatIsRejectedQuickly` | FAIL: `StackOverflowError` | pass (400) |
| `searchWith10000TermsIsRejected` | pass (parsed) | pass (400, operator limit) |
| `searchWithDeeplyNestedParenthesesIsRejectedQuickly` | FAIL: `StackOverflowError` | pass (400) |
| `searchInExpandWithDeeplyNestedParenthesesIsRejectedQuickly` | FAIL: `StackOverflowError` | pass (400) |
| `searchEdgeCasesAreRejected` (unterminated phrase, `NOT NOT`, empty, `(`, trailing `AND`) | pass (400) | pass (400) |
| `keyPredicateWith10000PairsIsRejectedQuickly` | pass (400) | pass (400) |
| `hugeAndNegativeIntegerOptionsAreRejected` | FAIL: 100,060-character error message | pass (400, bounded message) |
| `aliasInFilterNestedInSelectIsNotAServerError` | FAIL: `NullPointerException` | pass |
| `expandOnAllIsNotAServerError` | FAIL: `NullPointerException` | pass (400) |
| `unknownOptionNameOfOneMegabyteIsNotEchoed` | FAIL: 1,000,043-character error message | pass (400, bounded message) |
| `validRequestParses` | pass | pass |
| `limitsAreReleasedAfterARejectedParseOnTheSameThread` (added with the fixes) | n/a | pass |

The whole class runs in about 0.5 s after the fixes.

## Findings

### C1 — Critical — alias values expand exponentially (fixed)

- Where: `ParserHelper.java:276-306` (`parseAliasValue`), reached from `ExpressionParser.java:533-541`.
- What a client can do: every reference to an alias parses the alias value again, and an alias value
  may refer to other aliases. `$filter=P eq @a0&@a0=@a1 add @a1&@a1=@a2 add @a2&...&@a30=1` (583
  bytes) costs 2^30 parses: one request occupies a worker thread for hours, a few requests take the
  service down. The existing cycle guard (the alias being resolved is removed from the map) stops
  cycles, not fan-out.
- First fix (not sufficient): a budget of 256 alias parses and a chain of 32 per outermost parse.
  The review found the budget restarting for every `$orderby` term, `$compute` item and query option,
  and `concat(@b,@b)` fan-out counting no operators: `$orderby=@a,@a,...` (1,000 terms) over a 2^7
  fan-out still cost 255,000 parses inside an 8 kB URL.
- Fix: `Parser.parseUri` opens one parser-limits scope for the whole request. Within it each alias
  value is parsed once per alias name, expected type and referring type and then reused
  (`ParserLimits.cachedAliasValue`), so legitimate repeated references cost one parse; at most
  `MAX_ALIAS_EXPANSIONS` (256) distinct alias parses per request and chains of at most
  `MAX_ALIAS_DEPTH` (32); 400 `LIMIT_EXCEEDED` beyond. A cached value is also reused inside an alias
  cycle, where the uncached parse would have seen one alias fewer; both are unresolved cycles.
- Tests: `ParserLimitsTest.exponentialAliasFanOutIsParsedOnceQuickly`,
  `orderByListOfFanOutAliasesIsBounded`, `orderByOfManyDistinctAliasesExhaustsTheRequestBudget`,
  `repeatedAliasInModerateOrderByParses`, `limitsAreReleasedAfterARejectedParseOnTheSameThread`.

### I1 — Important — expression recursion escapes the depth limit: `StackOverflowError` (fixed)

- Where: `ExpressionParser.java:205/253-271` counted only `parseExpression` calls of one parser
  instance. Not counted: `parseExprEquality` (`:294`, eq/ne recurse to the right), member paths
  (`parsePropertyPathExpr` `:1018`, recursing once per `/` segment through navigation and complex
  properties), and every construct parsed by a new parser instance whose counter starts at zero:
  function parameters (`ParserHelper.java:226`), alias values (`ParserHelper.java:293`) and
  `$count($filter=...)` (`ExpressionParser.java:1212`).
- What a client can do: `$filter=1 eq 1 eq 1 ...`, `$filter=NavOne/NavOne/.../P eq 1`,
  `$filter=F(p=F(p=...))`, `$filter=Nav/$count($filter=Nav/$count(...))` or a chain of 10,000
  aliases overflow the stack: a 500 (and an `Error` thrown through the request handling) from a
  request of a few hundred kB.
- Fix: one nesting depth for the whole outermost parse (`ParserLimits.enter`/`exit`), entered by
  `parseExpression`, by each recursive eq/ne operand and by each member-path segment. Nested parsers
  share it because it is kept per thread.
- Tests: `ParserLimitsTest.filterWithLongEqualityChainIsRejectedQuickly`,
  `filterWithLongNavigationPathIsRejectedQuickly`, `filterWithNestedFunctionParametersIsRejectedQuickly`,
  `filterWithNestedCountOptionsIsRejectedQuickly`, `longAliasChainIsRejectedQuickly`.

### I2 — Important — nested JSON and geo-collection literals overflow the tokenizer's stack (fixed)

- Where: `UriTokenizer.java:1505-1565` (`nextJsonValue` and `nextJsonArrayOrObject` recurse into
  each other), `UriTokenizer.java:1419-1468` (`nextGeo` and `nextCollection`).
- What a client can do: `$filter=[[[[...` or `geography'SRID=0;Collection(Collection(...` with
  50,000 levels: `StackOverflowError` while the tokenizer merely tries the token.
- Fix: the tokenizer counts the literal nesting and does not recognize a literal deeper than
  `MAX_NESTING_DEPTH`; the parser then reports the usual syntax error (400).
- Tests: `ParserLimitsTest.filterWithDeeplyNestedJsonArrayIsRejectedQuickly`,
  `filterWithDeeplyNestedGeoCollectionIsRejectedQuickly`.

### I3 — Important — nested `$expand`, `$select`, `$apply` and `$search` recurse without a limit (fixed)

- Where: `ExpandParser.java:270` (a nested `$expand` parses with a new `ExpandParser`),
  `SelectParser.java:326` (nested `$select`), `ApplyParser.java:463-466` (`concat`), `:280` (inline
  aggregate), `:485-490` (`expand` transformation), `SearchParser.java:75` and
  `search/SearchParser.java:108` (parenthesized groups).
- What a client can do: `$expand=NavOne($expand=NavOne(...))` 10,000 deep,
  `$apply=concat(concat(...),identity)`, `$search=((((...a))))` 100,000 deep: `StackOverflowError`.
- Fix: each of these levels enters the shared nesting depth.
- Tests: `ParserLimitsTest.deeplyNestedExpandIsRejectedQuickly`,
  `applyWithDeeplyNestedConcatIsRejectedQuickly`, `searchWithDeeplyNestedParenthesesIsRejectedQuickly`,
  `searchInExpandWithDeeplyNestedParenthesesIsRejectedQuickly`; `expandWithLevelsMaxNested20DeepIsAccepted`
  pins that a realistic nesting still parses.

### I4 — Important — unbounded operator chains build unbounded trees (fixed)

- Where: the operator loops of `ExpressionParser.java:259-305, 312-387, 390-447` and of both search
  parsers.
- What a client can do: the chains are parsed iteratively, so a 1 MB `$filter=P eq 'x' and P eq 'x'
  and ...` parses into a left-deep tree about 77,000 operators deep (about 170 ms). Every recursive consumer
  then overflows its stack on it: the application's `ExpressionVisitor`, `toString()` in error
  messages, the debug output. A `$search` of 10,000 words builds the same kind of tree.
- Fix: at most `MAX_OPERATORS` (5,000; 1,000 in the first fix round, raised for generated `or`
  chains) binary and unary operators per expression or `$search`, alias values and nested
  expressions included.
- Tests: `ParserLimitsTest.filterOfOneMegabyteIsRejectedWithinOneSecond`,
  `searchWith10000TermsIsRejected`; `filterWithRealisticOrChainIsAccepted`,
  `filterWithGeneratedOrChainOf1500OperatorsIsAccepted` and `filterWithLongInListIsBounded` pin what
  stays allowed.

### I5 — Important — an alias in a `$filter`/`$orderby` nested in `$select` is a 500 (fixed)

- Where: `SelectParser.java:330` and `:334` pass `null` as the alias map;
  `ExpressionParser.java:535` (`aliases.containsKey`) and `ParserHelper.java:217` dereference it.
- What a client can do: `$select=CollProp($filter=$it eq @p)&@p='x'`: `NullPointerException`, 500.
- Fix: `ExpressionParser.parse` treats a missing alias map as empty; such an alias stays unresolved,
  as an alias without a value does everywhere else (resolving it is D6).
- Test: `ParserLimitsTest.aliasInFilterNestedInSelectIsNotAServerError`.

### I6 — Important — `$all?$expand=<path>` is a 500 (fixed)

- Where: `ExpandParser.java:143` and `:215` dereference the referenced type, which is `null` for
  `$all` (`Parser.java:525-533` lets `$expand` through for `$all`).
- What a client can do: `GET $all?$expand=Nav`: `NullPointerException`, 500.
- Fix: an expand path on a resource without a structured type is a `UriParserSemanticException`
  (`ONLY_FOR_STRUCTURAL_TYPES`, 400); `$expand=*` keeps working.
- Test: `ParserLimitsTest.expandOnAllIsNotAServerError`.

### I7 — Important — error messages echo request text without a bound (fixed)

- Where: message keys that quote request values, for example
  `WRONG_VALUE_FOR_SYSTEM_QUERY_OPTION` with the whole option value (`Parser.java:393-455, 604-606`,
  `ParserHelper.java:877-886`), `UNKNOWN_SYSTEM_QUERY_OPTION` with the option name (`Parser.java:469,
  476`), `SearchTokenizerException.NOT_EXPECTED_TOKEN` with the whole search query
  (`search/SearchTokenizer.java:582`), `SearchParserException.TOKENIZER_EXCEPTION` with the
  tokenizer's message including the scanned literal (`search/SearchParser.java:54`),
  `UNKNOWN_PART` with an alias value (`ParserHelper.java:301`), `MUST_BE_LAST_SEGMENT` with a path
  segment.
- What a client can do: reflect arbitrary text into the 400 body (`$top=<100 kB>` returned a 100 kB
  message, an unknown option name of 1 MB a 1 MB message): response amplification and a reflection
  vector for anything that renders the error.
- Fix: the constructors of `UriParserException` (and so of the syntax, semantic and search
  exceptions) and of `UriValidationException` shorten every message parameter to
  `MAX_ECHO_LENGTH` (100) characters, ending in `...`. One place covers every current and future key.
- Tests: `ParserLimitsTest.hugeAndNegativeIntegerOptionsAreRejected`,
  `unknownOptionNameOfOneMegabyteIsNotEchoed`; every `ParserLimitsTest` case also asserts a message of
  at most 1,000 characters.

### M1 — Minor — `$orderby`, `$select`, `$expand` and `$compute` lists have no size limit (fixed)

- Where: `OrderByParser.java:62`, `SelectParser.java:81`, `ExpandParser.java:87`,
  `ComputeParser.java:66`.
- What a client can do: 10,000 sort keys or select items (linear in the input, so only the
  processing that follows is costly, e.g. 10,000 sort keys handed to the data layer).
- Fix: `MAX_LIST_ITEMS` (1,000) per list.
- Tests: `ParserLimitsTest.orderByWith10000TermsIsRejectedQuickly`,
  `selectWith10000ItemsIsRejectedQuickly`, `expandWith10000ItemsIsRejectedQuickly`,
  `computeWith10000ItemsIsRejectedQuickly`.

### M2 — Minor — PUT/PATCH/POST option check looks at the last option only (fixed)

- Where: `UriValidator.java:376-385` (`checkIfSelectOrExpand` overwrites its result in the loop).
- What a client can do: `PATCH ES(1)?$filter=...&$select=...` passed validation although `$filter` is
  not allowed on a write; whether it passed depended on the option order. The processor ignores the
  extra option, so this let a request through that should be a 400 rather than leaking anything.
- Fix: every option must be `$select` or `$expand` (`$schemaversion` stays exempt, as before).
  Behaviour change for the changelog: `PUT`/`PATCH`/`POST ...?$select=...&$format=json` is now a 400,
  as `$format` alone already was on these methods.
- Test: `UriValidatorTest.otherOptionNextToSelectOrExpandNotAllowedForHttpPutPatchAndPost` (server-test).

### M3 — Minor — each alias level copied the whole alias map (fixed)

- Where: `ParserHelper.java:291` (`new HashMap<>(aliases)` per alias resolution).
- What a client can do: with many aliases defined, every resolution costs a copy of all of them
  (10,000 aliases x chain length).
- Fix: a read-only view that hides the alias being resolved (`ParserHelper.AliasesWithout`); the cycle
  guard is unchanged.
- Tests: `ParserLimitsTest.longAliasChainIsRejectedQuickly`, `aliasCycleIsBounded`,
  `aliasSelfReferenceIsBounded`, `shortAliasChainIsAccepted`.

### M4 — Minor — non-ASCII letters fold to option names (fixed)

- Where: `UriTokenizer.java:769-779` (`nextConstantIgnoreCase` uses `String.equalsIgnoreCase`, which
  folds the dotless i, the long s and the Kelvin sign to ASCII letters) and
  `SystemQueryOptionKind.get` (server-api; `toLowerCase(Locale.ROOT)` maps the Kelvin sign to `k`).
- What a client can do: `$fılter`, `$ſelect` or `$sKip` were accepted as `$filter`,
  `$select`, `$skip` (nested in `$expand`, and `$skip` at top level). A gateway or WAF in front that
  inspects option names by their ASCII spelling can be bypassed.
- Fix: case folding of keywords and option names is ASCII only.
- Tests: `UriTokenizerTest.nestedOptionNamesAreCaseInsensitiveAndDollarIsOptional` (extended),
  `SystemQueryOptionKindTest.onlyAsciiLettersFoldToOptionNames` (server-api).

### D1 — Minor — the query string is split with quote and parenthesis awareness across options (deferred)

- Where: `UriDecoder.java:79-112` (OLINGO-1518).
- What a client can do: an apostrophe or an unbalanced `(` in one option makes `&` inside the rest of
  the query part of that option: `x=it's&$top=1` hides `$top=1` inside the custom option `x`. Not a
  resource problem; a parsing-differential surprise for a gateway that splits the query normally.
- Deferred: the behaviour is what OLINGO-1518 introduced on purpose (slashes and ampersands inside
  quoted function parameters); changing it needs its own compatibility decision.

### D2 — Minor — the tokenizer's single save slot is overwritten by nested saves (deferred)

- Where: `UriTokenizer.java:224-236`, used by `ApplyParser.java:264` (`parseAggregateExpr`, which
  recurses into inline aggregates and into the expression parser) and by the alternate-key parsing.
- What a client can do: a nested `saveState` replaces the outer one, so the outer
  `returnToSavedState` backtracks to the wrong position: a mis-parse or a misleading 400 for unusual
  `$apply` aggregates. Not a resource problem (no loop: the index only moves forward between saves).
- Deferred: needs a stack of saved states and `$apply` regression cases beyond this review.

### D3 — Minor — developer messages still carry request text (deferred)

- Where: the first constructor argument of the parser exceptions, for example
  `"Alias already specified! Name: " + optionName` (`Parser.java:166`) and the search tokenizer's
  state dumps.
- What a client can do: nothing directly: `getMessage()` is not sent to clients (the 400 body uses the
  translated key, now bounded); it reaches the DEBUG log and the opt-in debug output.
- Deferred: bounded by the request size; changing ~150 call sites for log hygiene is out of scope.

### D4 — Minor — the limits are constants (deferred)

- A consumer with a legitimately deeper `$expand` or longer `$select` cannot raise the limits without
  rebuilding. No comparable setter exists on `Parser` or `OData`, so per the brief the constants ship in
  this release; a setter on `Parser` can be added later without changing the defaults.

### D5 — Minor — `$levels=max` and large `$levels` values are accepted (deferred to the serializer review)

- `$levels=max` and `$levels=2147483647` parse (the value is validated as a positive `int`); how deep
  the serializer then expands is decided in `ODataJsonSerializer`/`ODataXmlSerializer`, which the JSON
  serializer review (Task 9) covers. Nested `$expand` options themselves are bounded by I3.

### D6 — Minor — aliases in options nested in `$select` are not resolved (deferred)

- Where: `SelectParser.java:330, 334` create the nested `$filter`/`$orderby` parsers without the
  request's alias map (I5 made that safe, not complete).
- What a client can do: `$select=Coll($filter=$it eq @p)&@p='x'` parses, but `@p` stays an
  unresolved alias (`AliasImpl` without a value) instead of `'x'`; the processor sees no value.
- Deferred: `Parser.parseSelectOption` and `ExpandParser`'s nested `$select` must pass the alias map
  into `SelectParser`, a constructor change with its own tests.

## Checked and clean

- `String.format`/`Formatter` with user text: messages are formatted from bundle keys with request
  values as arguments only; no request text is ever used as a format string.
- Regular expressions: one fixed pattern (`Parser.getFormEncodedValue`, `replaceAll("\\+", " ")`); no
  nested quantifiers; the tokenizers scan characters without regex.
- Tokenizer backtracking: each token scanner restores the index and runs in time linear in what it
  scans; the expression parser tries a fixed number of token kinds per position, so no input causes
  quadratic re-scanning beyond the literal scanners' single forward pass (identifiers are capped at
  128 characters by `nextODataIdentifier`).
- `toLowerCase`/`toUpperCase`: none without `Locale.ROOT` in the parser, search and validator
  packages; the remaining case-insensitive comparisons are M4 (fixed) and the `$format` values
  (`equalsIgnoreCase` against `json`/`xml`/`atom`, where a non-ASCII spelling only selects a format).
- `$search` edge cases: an unterminated phrase, `NOT NOT a`, an empty query, a lone `(` and a
  trailing `AND` are 400s (`ParserLimitsTest.searchEdgeCasesAreRejected`); `%28`/`%29`/`%22` in the
  decoded query are rejected by the tokenizer.
- Alias cycles and self-reference: the alias being resolved is hidden from its own value, so
  `@a=@b&@b=@a` and `@a=@a` terminate (now also bounded by C1).
- Integer options: `$top`, `$skip` and the nested `$top`/`$skip`/`$levels` use `Integer.parseInt`;
  overflow and negative values are 400s, `$levels=0` is a 400, and the echoed value is bounded (I7).
- Key predicates: a key of 10,000 `name=value` pairs is rejected after the declared key properties
  (`compoundKey` stops on the first duplicate or surplus pair).
- `UriValidator` tables: `$count` segment with `$top` is a 400 (the `entitySetCount` row allows only
  `$filter`, `$search`, `$apply`, `$deltatoken`, `$schemaversion`); `$batch` with `$format` is a 400;
  `$id` only on `$entity` and `DELETE` of references; resource kinds without a row are a
  `UriValidationException`, not an index error.
- Task 7's `$entity` changes in `Parser.java:127-137, 215-257`: the recursion flag and the root-prefix
  check are correct; the nested `Parser` shares the per-thread limits like any other nested parser.
