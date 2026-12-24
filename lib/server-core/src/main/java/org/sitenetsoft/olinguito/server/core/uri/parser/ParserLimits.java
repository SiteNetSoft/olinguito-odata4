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
 */
package org.sitenetsoft.olinguito.server.core.uri.parser;

import java.util.HashMap;
import java.util.Map;

import org.sitenetsoft.olinguito.commons.api.edm.EdmType;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.expression.Expression;

/**
 * The limits the URI parser enforces on hostile input, in one place.
 * <p>
 * Every recursive construct of the query-option grammars (parenthesized and right-recursive
 * expressions, member paths, function parameters, lambda predicates, <code>$count(...)</code>
 * options, alias values, nested <code>$expand</code> and <code>$select</code> options,
 * <code>$apply</code> transformations and <code>$search</code> groups) counts against one nesting
 * depth. The parsers of those constructs create one another, so the depth is kept per thread
 * for the duration of one outermost parse: it mirrors the depth of the Java call stack and
 * is released as soon as the outermost parse returns, normally or by an exception.
 * {@link Parser#parseUri} is such an outermost parse, so the alias budgets and the parsed alias
 * values cover a whole request; the operator budget covers one expression (or one
 * <code>$search</code>), alias values and nested expressions included.
 * <p>
 * Internal: this class is public only because the search parsers live in a subpackage.
 * It is not API and may change without notice.
 * <p>
 * A request that exceeds a limit is rejected with a {@link UriParserSyntaxException}
 * (400 Bad Request); it never reaches a {@link StackOverflowError} or an unbounded amount of work.
 */
public final class ParserLimits {

  /**
   * Maximum nesting depth of one outermost parse. Parenthesized expressions had this limit
   * before it covered the other recursive constructs; 128 levels are far beyond what a
   * hand-written or generated request needs and keep the Java stack below a few hundred kB.
   */
  public static final int MAX_NESTING_DEPTH = 128;

  /**
   * Maximum number of operators (binary and unary) in one expression or <code>$search</code>,
   * alias values and nested expressions included. The operator chains themselves are parsed
   * iteratively, but they build trees as deep as they are long, and the expression visitors of
   * applications walk those trees recursively; 5,000 levels are still well within a thread's stack.
   * A generated <code>or</code> chain that fills an 8 kB URL (a multi-select of a UI) has about
   * 1,500 operators.
   */
  public static final int MAX_OPERATORS = 5_000;

  /**
   * Maximum number of items in one list of <code>$orderby</code>, <code>$select</code> or
   * <code>$expand</code>. A type with more than 1,000 properties is not a realistic model.
   */
  public static final int MAX_LIST_ITEMS = 1_000;

  /**
   * Maximum length of a chain of aliases whose values refer to further aliases
   * (<code>@a=@b&amp;@b=@c...</code>). Real requests use one level, rarely two.
   */
  public static final int MAX_ALIAS_DEPTH = 32;

  /**
   * Maximum number of alias-value parses in one request. A value is parsed once per request,
   * alias name, expected type and referring type (see {@link #cachedAliasValue}), so the budget
   * limits the distinct parses; without that, aliases that refer twice to the next one would cost
   * 2^n parses for n aliases, and every <code>$orderby</code> term would start afresh.
   */
  public static final int MAX_ALIAS_EXPANSIONS = 256;

  /**
   * Maximum length of a request-derived value quoted in an error message; longer values are cut
   * and marked with "...". Enough for any identifier, qualified name or literal worth quoting.
   */
  public static final int MAX_ECHO_LENGTH = 100;

  private static final String ELLIPSIS = "...";

  private static final class State {
    private int depth;
    private int expressionNesting;
    private int operators;
    private int aliasDepth;
    private int aliasExpansions;
    private Map<AliasValueKey, Expression> aliasValues;
  }

  private record AliasValueKey(String name, EdmType type, EdmType referringType) {}

  private static final ThreadLocal<State> STATE = new ThreadLocal<>();

  private ParserLimits() {}

  /**
   * Enters one nesting level. Every successful call must be paired with {@link #exit()}
   * in a <code>finally</code> block. Internal, not API.
   * @return <code>false</code>, without entering, if the maximum nesting depth has been reached
   */
  public static boolean tryEnter() {
    State state = STATE.get();
    if (state == null) {
      state = new State();
      STATE.set(state);
    }
    if (state.depth >= MAX_NESTING_DEPTH) {
      return false;
    }
    state.depth++;
    return true;
  }

  /**
   * Leaves the nesting level entered by {@link #tryEnter()}; the budgets are reset at the outermost level.
   * Internal, not API.
   */
  public static void exit() {
    final State state = STATE.get();
    if (state != null && --state.depth <= 0) {
      STATE.remove();
    }
  }

  /**
   * Starts an expression (or a <code>$search</code>) within an entered level: the outermost one
   * resets the operator budget, nested ones (function parameters, alias values, <code>$count</code>
   * options) share it. Must be paired with {@link #endExpression()}. Internal, not API.
   */
  public static void beginExpression() {
    final State state = STATE.get();
    if (state != null && state.expressionNesting++ == 0) {
      state.operators = 0;
    }
  }

  /** Ends the expression started by {@link #beginExpression()}. Internal, not API. */
  public static void endExpression() {
    final State state = STATE.get();
    if (state != null) {
      state.expressionNesting--;
    }
  }

  /**
   * Counts one operator against {@link #MAX_OPERATORS}; to be called within an expression.
   * Internal, not API.
   * @return <code>false</code> if the operator exceeds the limit
   */
  public static boolean tryCountOperator() {
    final State state = STATE.get();
    return state == null || ++state.operators <= MAX_OPERATORS;
  }

  /**
   * Enters the resolution of an alias value: one nesting level plus one level of the alias chain
   * and one alias expansion. Must be paired with {@link #exitAlias()} on success.
   * @throws UriParserSyntaxException if a limit is exceeded; nothing has been entered then
   */
  static void enterAlias() throws UriParserSyntaxException {
    enter();
    final State state = STATE.get();
    if (state.aliasDepth >= MAX_ALIAS_DEPTH) {
      exit();
      throw limitExceeded("alias chain length", MAX_ALIAS_DEPTH);
    }
    if (state.aliasExpansions >= MAX_ALIAS_EXPANSIONS) {
      exit();
      throw limitExceeded("number of alias expansions", MAX_ALIAS_EXPANSIONS);
    }
    state.aliasDepth++;
    state.aliasExpansions++;
  }

  /**
   * Returns the value already parsed for an alias in this request, for the same expected type and
   * referring type, so that repeated references cost one parse.
   * @return the parsed value or <code>null</code>
   */
  static Expression cachedAliasValue(final String name, final EdmType type, final EdmType referringType) {
    final State state = STATE.get();
    return state == null || state.aliasValues == null ? null :
        state.aliasValues.get(new AliasValueKey(name, type, referringType));
  }

  /** Remembers a parsed alias value for the rest of the request, see {@link #cachedAliasValue}. */
  static void cacheAliasValue(final String name, final EdmType type, final EdmType referringType,
      final Expression value) {
    final State state = STATE.get();
    if (state != null) {
      if (state.aliasValues == null) {
        state.aliasValues = new HashMap<>();
      }
      state.aliasValues.put(new AliasValueKey(name, type, referringType), value);
    }
  }

  /** Leaves the alias resolution entered by {@link #enterAlias()}. */
  static void exitAlias() {
    final State state = STATE.get();
    if (state != null) {
      state.aliasDepth--;
    }
    exit();
  }

  /**
   * Enters one nesting level, see {@link #tryEnter()}.
   * @throws UriParserSyntaxException if the maximum nesting depth has been reached
   */
  static void enter() throws UriParserSyntaxException {
    if (!tryEnter()) {
      throw limitExceeded("nesting depth", MAX_NESTING_DEPTH);
    }
  }

  /**
   * Counts one operator, see {@link #tryCountOperator()}.
   * @throws UriParserSyntaxException if the operator exceeds the limit
   */
  static void countOperator() throws UriParserSyntaxException {
    if (!tryCountOperator()) {
      throw limitExceeded("number of operators", MAX_OPERATORS);
    }
  }

  /**
   * Checks the size of a list before one more item is added.
   * @param size the number of items already in the list
   * @throws UriParserSyntaxException if one more item would exceed {@link #MAX_LIST_ITEMS}
   */
  static void checkListSize(final int size) throws UriParserSyntaxException {
    if (size >= MAX_LIST_ITEMS) {
      throw limitExceeded("number of list items", MAX_LIST_ITEMS);
    }
  }

  static UriParserSyntaxException limitExceeded(final String limit, final int value) {
    return new UriParserSyntaxException("The URI exceeds the parser limit for the " + limit + " (" + value + ").",
        UriParserSyntaxException.MessageKeys.LIMIT_EXCEEDED, limit, Integer.toString(value));
  }

  /**
   * Shortens request-derived message parameters to {@link #MAX_ECHO_LENGTH} characters. Internal, not API.
   * @param parameters the parameters of an error message, may be <code>null</code>
   * @return the parameters, shortened where needed (a copy only if one had to be shortened)
   */
  public static String[] boundParameters(final String... parameters) {
    if (parameters == null) {
      return null;
    }
    String[] bounded = parameters;
    for (int i = 0; i < parameters.length; i++) {
      final String parameter = parameters[i];
      if (parameter != null && parameter.length() > MAX_ECHO_LENGTH) {
        if (bounded == parameters) {
          bounded = parameters.clone();
        }
        bounded[i] = parameter.substring(0, MAX_ECHO_LENGTH - ELLIPSIS.length()) + ELLIPSIS;
      }
    }
    return bounded;
  }
}
