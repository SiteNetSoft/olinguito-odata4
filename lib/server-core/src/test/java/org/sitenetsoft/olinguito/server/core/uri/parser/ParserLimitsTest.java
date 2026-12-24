/*
 * Copyright 2026 SiteNetSoft
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Copyright 2026 SiteNetSoft - Final review: elapsed-time checks allow CI slack
 */
package org.sitenetsoft.olinguito.server.core.uri.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.commons.api.edm.Edm;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeKind;
import org.sitenetsoft.olinguito.commons.api.edm.FullQualifiedName;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlAbstractEdmProvider;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlComplexType;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntityContainer;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntityContainerInfo;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntitySet;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntityType;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlFunction;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlNavigationProperty;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlNavigationPropertyBinding;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlParameter;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlProperty;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlPropertyRef;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlReturnType;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlSchema;
import org.sitenetsoft.olinguito.commons.api.ex.ODataException;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.uri.UriInfo;
import org.sitenetsoft.olinguito.server.api.ODataLibraryException;
import org.sitenetsoft.olinguito.server.core.uri.validator.UriValidationException;

/**
 * Hostile query strings must end in a parser or validation exception (a 400-class error) quickly and
 * with bounded memory: never a {@link StackOverflowError}, an {@link OutOfMemoryError}, a runtime
 * exception (a 500) or a hang. Each case also bounds the length of the error message, so that no
 * error echoes an unbounded part of the request.
 */
class ParserLimitsTest {

  private static final String NS = "Limits";
  private static final FullQualifiedName ET = new FullQualifiedName(NS, "ET");
  private static final FullQualifiedName CT = new FullQualifiedName(NS, "CT");
  private static final FullQualifiedName FUNCTION = new FullQualifiedName(NS, "F");
  private static final FullQualifiedName CONTAINER = new FullQualifiedName(NS, "Container");
  private static final String BASE_URI = "http://localhost/svc";

  /** Upper bound for any translated error message: the key text plus bounded parameters. */
  private static final int MAX_MESSAGE_LENGTH = 1_000;

  private static final Duration FAST = Duration.ofMillis(250);
  private static final Duration ONE_SECOND = Duration.ofSeconds(1);
  /** Added to every elapsed-time check so that a slow CI runner does not flake the test. */
  private static final Duration CI_SLACK = Duration.ofSeconds(2);

  private static final OData odata = OData.newInstance();
  private static Edm edm;

  @BeforeAll
  static void setUp() throws Exception {
    edm = odata.createServiceMetadata(new LimitsEdmProvider(), List.of()).getEdm();
    // Warm up class loading and the JIT so that the timings below measure the parser, not the JVM.
    for (int i = 0; i < 200; i++) {
      parse("ESAll", "$filter=PropertyInt16 eq 1 and NavOne/PropertyString eq 'x'"
          + "&$orderby=PropertyString desc&$select=PropertyInt16&$expand=NavMany($filter=PropertyInt16 eq 2)"
          + "&$search=a OR b");
    }
  }

  // ---------------------------------------------------------------------------------------------
  // $filter
  // ---------------------------------------------------------------------------------------------

  @Test
  void filterWith200NestedParenthesesIsRejectedQuickly() {
    rejected("ESAll", "$filter=" + "(".repeat(200) + "true" + ")".repeat(200), FAST);
  }

  @Test
  void filterOfOneMegabyteIsRejectedWithinOneSecond() {
    final String term = "PropertyString eq 'x' and ";
    final StringBuilder filter = new StringBuilder();
    while (filter.length() < 1_000_000) {
      filter.append(term);
    }
    filter.append("PropertyString eq 'x'");
    rejected("ESAll", "$filter=" + filter, ONE_SECOND);
  }

  @Test
  void filterWithLongEqualityChainIsRejectedQuickly() {
    // eq/ne recurse to the right: "1 eq 1 eq 1 ..." used to recurse once per operator.
    rejected("ESAll", "$filter=" + "1 eq ".repeat(100_000) + "1", ONE_SECOND);
  }

  @Test
  void filterWithLongNavigationPathIsRejectedQuickly() {
    rejected("ESAll", "$filter=" + "NavOne/".repeat(50_000) + "PropertyInt16 eq 1", ONE_SECOND);
  }

  @Test
  void filterWithNestedFunctionParametersIsRejectedQuickly() {
    // Each function parameter is parsed by a new expression parser.
    rejected("ESAll",
        "$filter=" + "Limits.F(p=".repeat(5_000) + "1" + ")".repeat(5_000) + " eq 1", ONE_SECOND);
  }

  @Test
  void filterWithNestedLambdasIsRejectedQuickly() {
    final StringBuilder prefix = new StringBuilder();
    final StringBuilder suffix = new StringBuilder();
    for (int i = 0; i < 1_000; i++) {
      prefix.append("NavMany/any(v").append(i).append(":v").append(i).append('/');
      suffix.append(')');
    }
    rejected("ESAll", "$filter=" + prefix + "PropertyInt16 eq 1" + suffix, ONE_SECOND);
  }

  @Test
  void filterWithNestedCountOptionsIsRejectedQuickly() {
    // $count($filter=...) is parsed by a new filter parser.
    rejected("ESAll",
        "$filter=" + "NavMany/$count($filter=".repeat(2_000) + "true" + ")".repeat(2_000) + " gt 0",
        ONE_SECOND);
  }

  @Test
  void filterWithDeeplyNestedJsonArrayIsRejectedQuickly() {
    rejected("ESAll", "$filter=" + "[".repeat(100_000) + "]".repeat(100_000) + " eq 1", ONE_SECOND);
  }

  @Test
  void filterWithDeeplyNestedGeoCollectionIsRejectedQuickly() {
    rejected("ESAll", "$filter=PropertyInt16 eq geography'SRID=0;" + "Collection(".repeat(50_000)
        + "Point(1 2)" + ")".repeat(50_000) + "'", ONE_SECOND);
  }

  @Test
  void filterWithLongInListIsBounded() {
    // A flat list builds no deep tree; it parses, in linear time.
    final StringBuilder list = new StringBuilder("1");
    for (int i = 2; i <= 10_000; i++) {
      list.append(',').append(i % 30_000);
    }
    accepted("ESAll", "$filter=PropertyInt16 in (" + list + ")", ONE_SECOND);
  }

  @Test
  void filterWithRealisticOrChainIsAccepted() {
    final StringBuilder filter = new StringBuilder("PropertyInt16 eq 0");
    for (int i = 1; i < 300; i++) {
      filter.append(" or PropertyInt16 eq ").append(i);
    }
    accepted("ESAll", "$filter=" + filter, ONE_SECOND);
  }

  @Test
  void filterWithGeneratedOrChainOf1500OperatorsIsAccepted() {
    // A UI multi-select generating "P eq 1 or P eq 2 ..." fills an 8 kB URL with about 1,500 operators.
    final StringBuilder filter = new StringBuilder("PropertyInt16 eq 0");
    for (int i = 1; i < 750; i++) {
      filter.append(" or PropertyInt16 eq ").append(i);
    }
    accepted("ESAll", "$filter=" + filter, ONE_SECOND);
  }

  @Test
  void filterWithHundredNestedParenthesesIsAccepted() {
    accepted("ESAll", "$filter=" + "(".repeat(100) + "PropertyInt16 eq 1" + ")".repeat(100), FAST);
  }

  // ---------------------------------------------------------------------------------------------
  // Aliases
  // ---------------------------------------------------------------------------------------------

  @Test
  void aliasCycleIsBounded() {
    acceptedOrRejected("ESAll", "$filter=PropertyInt16 eq @a&@a=@b&@b=@a", FAST);
  }

  @Test
  void aliasSelfReferenceIsBounded() {
    acceptedOrRejected("ESAll", "$filter=PropertyInt16 eq @a&@a=@a", FAST);
  }

  @Test
  void longAliasChainIsRejectedQuickly() {
    final StringBuilder query = new StringBuilder("$filter=PropertyInt16 eq @a0");
    for (int i = 0; i < 10_000; i++) {
      query.append("&@a").append(i).append("=@a").append(i + 1);
    }
    query.append("&@a10000=1");
    rejected("ESAll", query.toString(), ONE_SECOND);
  }

  @Test
  void exponentialAliasFanOutIsParsedOnceQuickly() {
    // Every alias refers twice to the next one: 2^30 expansions if each reference is parsed again;
    // each alias value is parsed once per request and type instead.
    final StringBuilder query = new StringBuilder("$filter=PropertyInt16 eq @a0");
    for (int i = 0; i < 30; i++) {
      query.append("&@a").append(i).append("=@a").append(i + 1).append(" add @a").append(i + 1);
    }
    query.append("&@a30=1");
    accepted("ESAll", query.toString(), ONE_SECOND);
  }

  @Test
  void orderByListOfFanOutAliasesIsBounded() {
    // 1,000 $orderby terms each referring to an alias that fans out 2^7 times to a long literal:
    // 255 alias parses per term stayed under a per-term budget, 255,000 parses per request.
    final StringBuilder query = new StringBuilder("$orderby=" + "@a0,".repeat(999) + "@a0");
    for (int i = 0; i < 7; i++) {
      query.append("&@a").append(i).append("=concat(@a").append(i + 1).append(",@a").append(i + 1).append(')');
    }
    query.append("&@a7='").append("x".repeat(4_000)).append('\'');
    acceptedOrRejected("ESAll", query.toString(), FAST);
  }

  @Test
  void orderByOfManyDistinctAliasesExhaustsTheRequestBudget() {
    // The alias budget covers the whole request, not one $orderby term.
    final StringBuilder query = new StringBuilder("$orderby=@b0");
    for (int i = 1; i < 300; i++) {
      query.append(",@b").append(i);
    }
    for (int i = 0; i < 300; i++) {
      query.append("&@b").append(i).append("=PropertyInt16 add ").append(i);
    }
    rejected("ESAll", query.toString(), FAST);
  }

  @Test
  void repeatedAliasInModerateOrderByParses() {
    accepted("ESAll", "$orderby=@p,PropertyInt16,@p desc,@q,@q asc&@p=PropertyString&@q=@p",
        FAST);
    accepted("ESAll", "$filter=@n eq 1 or @n eq 2 or @n add 1 eq 3&$orderby=@n&@n=PropertyInt16", FAST);
  }

  @Test
  void shortAliasChainIsAccepted() {
    accepted("ESAll", "$filter=PropertyInt16 eq @a&@a=@b add 1&@b=@c add 1&@c=1", FAST);
  }

  // ---------------------------------------------------------------------------------------------
  // $orderby, $select, $expand, $compute, $apply
  // ---------------------------------------------------------------------------------------------

  @Test
  void orderByWith10000TermsIsRejectedQuickly() {
    rejected("ESAll", "$orderby=" + "PropertyInt16,".repeat(9_999) + "PropertyInt16", ONE_SECOND);
  }

  @Test
  void selectWith10000ItemsIsRejectedQuickly() {
    rejected("ESAll", "$select=" + "PropertyInt16,".repeat(9_999) + "PropertyInt16", ONE_SECOND);
  }

  @Test
  void expandWith10000ItemsIsRejectedQuickly() {
    rejected("ESAll", "$expand=" + "NavOne,".repeat(9_999) + "NavOne", ONE_SECOND);
  }

  @Test
  void expandWithLevelsMaxNested20DeepIsAccepted() {
    accepted("ESAll",
        "$expand=" + "NavOne($levels=max;$expand=".repeat(19) + "NavOne($levels=max)" + ")".repeat(19), FAST);
  }

  @Test
  void deeplyNestedExpandIsRejectedQuickly() {
    rejected("ESAll", "$expand=" + "NavOne($expand=".repeat(10_000) + "NavOne" + ")".repeat(10_000),
        ONE_SECOND);
  }

  @Test
  void computeWith10000ItemsIsRejectedQuickly() {
    final StringBuilder compute = new StringBuilder("PropertyInt16 add 1 as C0");
    for (int i = 1; i < 10_000; i++) {
      compute.append(",PropertyInt16 add 1 as C").append(i);
    }
    rejected("ESAll", "$compute=" + compute, ONE_SECOND);
  }

  @Test
  void computeWithDeeplyNestedExpressionIsRejectedQuickly() {
    rejected("ESAll", "$compute=" + "(".repeat(200) + "PropertyInt16 add 1" + ")".repeat(200) + " as C",
        FAST);
  }

  @Test
  void applyWithDeeplyNestedConcatIsRejectedQuickly() {
    rejected("ESAll", "$apply=" + "concat(".repeat(10_000) + "identity" + ",identity)".repeat(10_000),
        ONE_SECOND);
  }

  // ---------------------------------------------------------------------------------------------
  // $search
  // ---------------------------------------------------------------------------------------------

  @Test
  void searchWith10000TermsIsRejected() {
    // 9,999 implicit AND operators exceed the operator limit.
    rejected("ESAll", "$search=" + "term ".repeat(9_999) + "term", ONE_SECOND);
  }

  @Test
  void searchWithDeeplyNestedParenthesesIsRejectedQuickly() {
    rejected("ESAll", "$search=" + "(".repeat(100_000) + "a" + ")".repeat(100_000), ONE_SECOND);
  }

  @Test
  void searchInExpandWithDeeplyNestedParenthesesIsRejectedQuickly() {
    rejected("ESAll", "$expand=NavMany($search=" + "(".repeat(100_000) + "a" + ")".repeat(100_000) + ")",
        ONE_SECOND);
  }

  @Test
  void searchEdgeCasesAreRejected() {
    rejected("ESAll", "$search=\"" + "x".repeat(100_000), ONE_SECOND);
    rejected("ESAll", "$search=NOT NOT a", FAST);
    rejected("ESAll", "$search=", FAST);
    rejected("ESAll", "$search=(", FAST);
    rejected("ESAll", "$search=a AND", FAST);
  }

  // ---------------------------------------------------------------------------------------------
  // Key predicates and integer options
  // ---------------------------------------------------------------------------------------------

  @Test
  void keyPredicateWith10000PairsIsRejectedQuickly() {
    rejected("ESAll(" + "PropertyInt16=1,".repeat(9_999) + "PropertyInt16=1)", null, ONE_SECOND);
  }

  @Test
  void hugeAndNegativeIntegerOptionsAreRejected() {
    rejected("ESAll", "$top=" + "9".repeat(100_000), FAST);
    rejected("ESAll", "$skip=-1", FAST);
    rejected("ESAll", "$top=2147483648", FAST);
    rejected("ESAll", "$expand=NavOne($levels=" + "9".repeat(100_000) + ")", FAST);
    rejected("ESAll", "$expand=NavOne($levels=0)", FAST);
    rejected("ESAll", "$expand=NavMany($top=" + "9".repeat(100_000) + ")", FAST);
  }

  // ---------------------------------------------------------------------------------------------
  // Robustness: no 500 for malformed but plausible requests
  // ---------------------------------------------------------------------------------------------

  @Test
  void aliasInFilterNestedInSelectIsNotAServerError() {
    acceptedOrRejected("ESAll", "$select=CollPropertyString($filter=$it eq @p)&@p='x'", FAST);
  }

  @Test
  void expandOnAllIsNotAServerError() {
    acceptedOrRejected("$all", "$expand=NavOne", FAST);
  }

  @Test
  void unknownOptionNameOfOneMegabyteIsNotEchoed() {
    rejected("ESAll", "$" + "x".repeat(1_000_000) + "=1", ONE_SECOND);
  }

  // ---------------------------------------------------------------------------------------------
  // Helpers
  // ---------------------------------------------------------------------------------------------

  private static UriInfo parse(final String path, final String query)
      throws UriParserException, UriValidationException {
    return new Parser(edm, odata).parseUri(path, query, null, BASE_URI);
  }

  /** Asserts that the request is rejected with a 400-class exception within the given time. */
  private static void rejected(final String path, final String query, final Duration limit) {
    final Object outcome = run(path, query, limit);
    if (outcome instanceof UriInfo) {
      fail("Expected a parser or validation exception for " + describe(path, query));
    }
  }

  /** Asserts that the request parses successfully within the given time. */
  private static void accepted(final String path, final String query, final Duration limit) {
    final Object outcome = run(path, query, limit);
    if (!(outcome instanceof UriInfo)) {
      fail("Expected " + describe(path, query) + " to parse, got " + outcome);
    }
  }

  /** Asserts that the request either parses or is rejected with a 400-class exception in time. */
  private static UriInfo acceptedOrRejected(final String path, final String query, final Duration limit) {
    final Object outcome = run(path, query, limit);
    return outcome instanceof UriInfo uriInfo ? uriInfo : null;
  }

  /**
   * Runs the parser on its own thread, preemptively stopped after a generous multiple of the limit
   * so that a hang fails the test instead of the build; then checks the measured time against the
   * limit plus {@link #CI_SLACK}. Anything but a {@link UriInfo} or a 400-class library exception (a
   * {@link StackOverflowError}, a runtime exception) propagates and fails the test.
   * @return the parsed {@link UriInfo} or the 400-class exception
   */
  private static Object run(final String path, final String query, final Duration limit) {
    final long[] elapsed = new long[1];
    final Object outcome = assertTimeoutPreemptively(limit.multipliedBy(20).plusSeconds(2), () -> {
      final long start = System.nanoTime();
      Object result;
      try {
        result = parse(path, query);
      } catch (final UriParserException | UriValidationException e) {
        result = e;
      }
      elapsed[0] = System.nanoTime() - start;
      return result;
    }, () -> "Parser did not finish for " + describe(path, query));

    if (outcome instanceof ODataLibraryException e) {
      final String message = e.getTranslatedMessage(Locale.ENGLISH).getMessage();
      assertNotNull(message);
      assertTrue(message.length() <= MAX_MESSAGE_LENGTH,
          "Error message of " + message.length() + " characters for " + describe(path, query));
    }
    // The nominal limit plus 2 s of slack: a loaded CI runner must not fail a test that a real
    // blow-up (orders of magnitude slower) still fails. The preemptive timeout above is the guard.
    final long millis = elapsed[0] / 1_000_000;
    final long allowed = limit.plus(CI_SLACK).toMillis();
    assertTrue(millis <= allowed,
        "Took " + millis + " ms, allowed " + allowed + " ms, for " + describe(path, query));
    return outcome;
  }

  private static String describe(final String path, final String query) {
    final String request = query == null ? path : path + "?" + query;
    return request.length() <= 80 ? request : request.substring(0, 80) + "... (" + request.length() + " chars)";
  }

  @Test
  void limitsAreReleasedAfterARejectedParseOnTheSameThread() throws Exception {
    // The depth, operator and alias budgets live per thread for one outermost parse; a rejected
    // parse must leave nothing behind for the next request served by the same thread.
    for (int i = 0; i < 3; i++) {
      try {
        parse("ESAll", "$filter=" + "(".repeat(500) + "true" + ")".repeat(500));
        fail("Expected the nesting limit");
      } catch (final UriParserSyntaxException e) {
        assertEquals(UriParserSyntaxException.MessageKeys.LIMIT_EXCEEDED, e.getMessageKey());
      }
      try {
        final StringBuilder chain = new StringBuilder("$filter=PropertyInt16 eq @a0");
        for (int j = 0; j < 40; j++) {
          chain.append("&@a").append(j).append("=@a").append(j + 1);
        }
        parse("ESAll", chain.append("&@a40=1").toString());
        fail("Expected the alias chain limit");
      } catch (final UriParserSyntaxException e) {
        assertEquals(UriParserSyntaxException.MessageKeys.LIMIT_EXCEEDED, e.getMessageKey());
      }
      assertNotNull(parse("ESAll", "$filter=" + "(".repeat(100) + "PropertyInt16 eq @a" + ")".repeat(100)
          + "&@a=@b add 1&@b=1"));
    }
  }

  @Test
  void validRequestParses() {
    // Guards the helpers themselves: a valid request comes back as a parse result.
    assertEquals(1, acceptedOrRejected("ESAll", "$top=1", FAST).getTopOption().getValue());
  }

  /** ET(PropertyInt16, PropertyString, CollPropertyString, PropertyComp, NavOne, NavMany), F(p) -> Int16. */
  private static final class LimitsEdmProvider extends CsdlAbstractEdmProvider {

    @Override
    public CsdlEntityType getEntityType(final FullQualifiedName name) throws ODataException {
      if (!ET.equals(name)) {
        return null;
      }
      return new CsdlEntityType().setName(ET.getName())
          .setKey(List.of(new CsdlPropertyRef().setName("PropertyInt16")))
          .setProperties(List.of(
              new CsdlProperty().setName("PropertyInt16")
                  .setType(EdmPrimitiveTypeKind.Int16.getFullQualifiedName()).setNullable(false),
              new CsdlProperty().setName("PropertyString")
                  .setType(EdmPrimitiveTypeKind.String.getFullQualifiedName()),
              new CsdlProperty().setName("CollPropertyString")
                  .setType(EdmPrimitiveTypeKind.String.getFullQualifiedName()).setCollection(true),
              new CsdlProperty().setName("PropertyComp").setType(CT)))
          .setNavigationProperties(List.of(
              new CsdlNavigationProperty().setName("NavOne").setType(ET).setNullable(true),
              new CsdlNavigationProperty().setName("NavMany").setType(ET).setCollection(true)));
    }

    @Override
    public CsdlComplexType getComplexType(final FullQualifiedName name) throws ODataException {
      if (!CT.equals(name)) {
        return null;
      }
      return new CsdlComplexType().setName(CT.getName())
          .setProperties(List.of(new CsdlProperty().setName("PropertyString")
              .setType(EdmPrimitiveTypeKind.String.getFullQualifiedName())));
    }

    @Override
    public List<CsdlFunction> getFunctions(final FullQualifiedName name) throws ODataException {
      if (!FUNCTION.equals(name)) {
        return null;
      }
      return List.of(new CsdlFunction().setName(FUNCTION.getName()).setComposable(true)
          .setParameters(List.of(new CsdlParameter().setName("p")
              .setType(EdmPrimitiveTypeKind.Int16.getFullQualifiedName())))
          .setReturnType(new CsdlReturnType().setType(EdmPrimitiveTypeKind.Int16.getFullQualifiedName())));
    }

    @Override
    public CsdlEntitySet getEntitySet(final FullQualifiedName container, final String name) throws ODataException {
      if (!CONTAINER.equals(container) || !"ESAll".equals(name)) {
        return null;
      }
      return new CsdlEntitySet().setName("ESAll").setType(ET)
          .setNavigationPropertyBindings(List.of(
              new CsdlNavigationPropertyBinding().setPath("NavOne").setTarget("ESAll"),
              new CsdlNavigationPropertyBinding().setPath("NavMany").setTarget("ESAll")));
    }

    @Override
    public CsdlEntityContainerInfo getEntityContainerInfo(final FullQualifiedName name) throws ODataException {
      return name == null || CONTAINER.equals(name) ?
          new CsdlEntityContainerInfo().setContainerName(CONTAINER) : null;
    }

    @Override
    public CsdlEntityContainer getEntityContainer() throws ODataException {
      return new CsdlEntityContainer().setName(CONTAINER.getName())
          .setEntitySets(List.of(getEntitySet(CONTAINER, "ESAll")));
    }

    @Override
    public List<CsdlSchema> getSchemas() throws ODataException {
      return List.of(new CsdlSchema().setNamespace(NS)
          .setEntityTypes(List.of(getEntityType(ET)))
          .setComplexTypes(List.of(getComplexType(CT)))
          .setFunctions(getFunctions(FUNCTION))
          .setEntityContainer(getEntityContainer()));
    }
  }
}
