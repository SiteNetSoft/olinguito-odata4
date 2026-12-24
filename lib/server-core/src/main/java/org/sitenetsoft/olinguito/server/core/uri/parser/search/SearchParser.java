/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Copyright 2026 SiteNetSoft - parser review: nested groups count against the nesting depth, operators
 *   against ParserLimits.MAX_OPERATORS
 */
package org.sitenetsoft.olinguito.server.core.uri.parser.search;

import java.util.Iterator;
import java.util.List;

import org.sitenetsoft.olinguito.server.api.uri.queryoption.SearchOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.search.SearchBinaryOperatorKind;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.search.SearchExpression;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.search.SearchTerm;
import org.sitenetsoft.olinguito.server.core.uri.parser.ParserLimits;
import org.sitenetsoft.olinguito.server.core.uri.parser.search.SearchQueryToken.Token;
import org.sitenetsoft.olinguito.server.core.uri.queryoption.SearchOptionImpl;

/*
 * Rewritten grammar
 * 
 * SearchExpr ::= ExprOR
 * ExprOR ::= ExprAnd ('OR' ExprAnd)*
 * ExprAnd ::= Term ('AND'? Term)*
 * Term ::= ('NOT')? (Word | Phrase)
 * | '(' Expr ')'
 */

public class SearchParser {

  private Iterator<SearchQueryToken> tokens;
  private SearchQueryToken token;

  public SearchOption parse(final String searchQuery) throws SearchParserException, SearchTokenizerException {
    SearchTokenizer tokenizer = new SearchTokenizer();
    SearchExpression searchExpression;
    try {
      searchExpression = parse(tokenizer.tokenize(searchQuery));
    } catch (SearchTokenizerException e) {
      String message = e.getMessage();
      throw new SearchParserException("Tokenizer exception with message: " + message, e,
          SearchParserException.MessageKeys.TOKENIZER_EXCEPTION, message);
    }
    final SearchOptionImpl searchOption = new SearchOptionImpl();
    searchOption.setSearchExpression(searchExpression);
    return searchOption;
  }

  protected SearchExpression parse(final List<SearchQueryToken> tokens) throws SearchParserException {
    // The operator budget covers one $search.
    enter();
    ParserLimits.beginExpression();
    try {
      return parseTokens(tokens);
    } finally {
      ParserLimits.endExpression();
      ParserLimits.exit();
    }
  }

  private SearchExpression parseTokens(final List<SearchQueryToken> tokens) throws SearchParserException {
    this.tokens = tokens.iterator();
    nextToken();
    if (token == null) {
      throw new SearchParserException("No search String", SearchParserException.MessageKeys.NO_EXPRESSION_FOUND);
    }
    SearchExpression searchExpression = processSearchExpression();
    if (!isEof()) {
      throw new SearchParserException("Token left after end of search query parsing.",
          SearchParserException.MessageKeys.INVALID_END_OF_QUERY, getTokenAsString());
    }
    return searchExpression;
  }

  private SearchExpression processSearchExpression() throws SearchParserException {
    return processExprOr();
  }

  private SearchExpression processExprOr() throws SearchParserException {
    // Parenthesized groups recurse into this method.
    enter();
    try {
      return processExprOrContent();
    } finally {
      ParserLimits.exit();
    }
  }

  private SearchExpression processExprOrContent() throws SearchParserException {
    SearchExpression left = processExprAnd();

    while (isToken(Token.OR)) {
      countOperator();
      nextToken(); // Match OR
      final SearchExpression right = processExprAnd();
      left = new SearchBinaryImpl(left, SearchBinaryOperatorKind.OR, right);
    }

    return left;
  }

  private SearchExpression processExprAnd() throws SearchParserException {
    SearchExpression left = processTerm();

    while (isToken(Token.AND) || isTerm()) {
      countOperator();
      if (isToken(Token.AND)) {
        nextToken(); // Match AND
      }
      final SearchExpression right = processTerm();
      left = new SearchBinaryImpl(left, SearchBinaryOperatorKind.AND, right);
    }

    return left;
  }

  private SearchExpression processTerm() throws SearchParserException {
    if (isToken(SearchQueryToken.Token.OPEN)) {
      nextToken(); // Match OPEN
      final SearchExpression expr = processExprOr();
      processClose();

      return expr;
    } else {
      // ('NOT')? (Word | Phrase)
      if (isToken(SearchQueryToken.Token.NOT)) {
        return processNot();
      }
      return processWordOrPhrase();
    }
  }

  private void processClose() throws SearchParserException {
    if (isToken(Token.CLOSE)) {
      nextToken();
    } else {
      throw new SearchParserException("Missing close bracket after open bracket.",
          SearchParserException.MessageKeys.MISSING_CLOSE);
    }
  }

  private SearchExpression processNot() throws SearchParserException {
    nextToken();
    if (isToken(Token.WORD) || isToken(Token.PHRASE)) {
      return new SearchUnaryImpl(processWordOrPhrase());
    }

    final String tokenAsString = getTokenAsString();
    throw new SearchParserException("NOT must be followed by a term not a " + tokenAsString,
        SearchParserException.MessageKeys.INVALID_NOT_OPERAND, tokenAsString);
  }

  private SearchTerm processWordOrPhrase() throws SearchParserException {
    if (isToken(Token.PHRASE)) {
      return processPhrase();
    } else if (isToken(Token.WORD)) {
      return processWord();
    }

    final String tokenName = getTokenAsString();
    throw new SearchParserException("Expected PHRASE||WORD found: " + tokenName,
        SearchParserException.MessageKeys.EXPECTED_DIFFERENT_TOKEN,
        Token.PHRASE.name() + Token.WORD.name(), tokenName);
  }

  private SearchTerm processWord() {
    String literal = token.getLiteral();
    nextToken();
    return new SearchTermImpl(literal);
  }

  private SearchTerm processPhrase() {
    String literal = token.getLiteral();
    nextToken();
    return new SearchTermImpl(literal.substring(1, literal.length() - 1));
  }

  private boolean isTerm() {
    return isToken(SearchQueryToken.Token.NOT)
        || isToken(SearchQueryToken.Token.PHRASE)
        || isToken(SearchQueryToken.Token.WORD)
        || isToken(SearchQueryToken.Token.OPEN);
  }

  private boolean isEof() {
    return token == null;
  }

  private boolean isToken(final SearchQueryToken.Token toCheckToken) {
    return token != null && token.getToken() == toCheckToken;
  }

  private void nextToken() {
    if (tokens.hasNext()) {
      token = tokens.next();
    } else {
      token = null;
    }
  }

  private String getTokenAsString() {
    return token == null ? "<EOF>" : token.getToken().name();
  }

  private static void enter() throws SearchParserException {
    if (!ParserLimits.tryEnter()) {
      throw limitExceeded("nesting depth", ParserLimits.MAX_NESTING_DEPTH);
    }
  }

  private static void countOperator() throws SearchParserException {
    if (!ParserLimits.tryCountOperator()) {
      throw limitExceeded("number of operators", ParserLimits.MAX_OPERATORS);
    }
  }

  private static SearchParserException limitExceeded(final String limit, final int value) {
    return new SearchParserException("The search query exceeds the parser limit for the " + limit + ".",
        SearchParserException.MessageKeys.LIMIT_EXCEEDED, limit, Integer.toString(value));
  }
}
