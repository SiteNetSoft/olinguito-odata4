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
package org.sitenetsoft.olinguito.server.core.uri.parser;

import org.sitenetsoft.olinguito.server.api.uri.queryoption.SearchOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.search.SearchBinaryOperatorKind;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.search.SearchExpression;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.search.SearchTerm;
import org.sitenetsoft.olinguito.server.core.uri.parser.UriTokenizer.TokenKind;
import org.sitenetsoft.olinguito.server.core.uri.parser.search.SearchBinaryImpl;
import org.sitenetsoft.olinguito.server.core.uri.parser.search.SearchParserException;
import org.sitenetsoft.olinguito.server.core.uri.parser.search.SearchTermImpl;
import org.sitenetsoft.olinguito.server.core.uri.parser.search.SearchUnaryImpl;
import org.sitenetsoft.olinguito.server.core.uri.queryoption.SearchOptionImpl;

/**
 * Parses search expressions according to the following (rewritten) grammar:
 * <pre>
 * SearchExpr  ::= ExprOR
 * ExprOR      ::= ExprAnd ('OR' ExprAnd)*
 * ExprAnd     ::= Term ('AND'? Term)*
 * Term        ::= ('NOT'? (Word | Phrase)) | ('(' SearchExpr ')')
 * </pre> 
 */
public class SearchParser {

  public SearchOption parse(UriTokenizer tokenizer) throws SearchParserException {
    // The operator budget covers one $search.
    enter();
    ParserLimits.beginExpression();
    try {
      SearchOptionImpl searchOption = new SearchOptionImpl();
      searchOption.setSearchExpression(processExprOr(tokenizer));
      return searchOption;
    } finally {
      ParserLimits.endExpression();
      ParserLimits.exit();
    }
  }

  private SearchExpression processExprOr(UriTokenizer tokenizer) throws SearchParserException {
    // Parenthesized groups recurse into this method.
    enter();
    try {
      return processExprOrContent(tokenizer);
    } finally {
      ParserLimits.exit();
    }
  }

  private SearchExpression processExprOrContent(UriTokenizer tokenizer) throws SearchParserException {
    SearchExpression left = processExprAnd(tokenizer);

    while (tokenizer.next(TokenKind.OrOperatorSearch)) {
      countOperator();
      final SearchExpression right = processExprAnd(tokenizer);
      left = new SearchBinaryImpl(left, SearchBinaryOperatorKind.OR, right);
    }

    return left;
  }

  private SearchExpression processExprAnd(UriTokenizer tokenizer) throws SearchParserException {
    SearchExpression left = processTerm(tokenizer);

    while (tokenizer.next(TokenKind.AndOperatorSearch)) { 
      // Could be whitespace or whitespace-surrounded 'AND'.
      countOperator();
      final SearchExpression right = processTerm(tokenizer);
      left = new SearchBinaryImpl(left, SearchBinaryOperatorKind.AND, right);
    }

    return left;
  }

  private SearchExpression processTerm(UriTokenizer tokenizer) throws SearchParserException {
    if (tokenizer.next(TokenKind.OPEN)) {
      ParserHelper.bws(tokenizer);
      final SearchExpression expr = processExprOr(tokenizer);
      ParserHelper.bws(tokenizer);
      if (!tokenizer.next(TokenKind.CLOSE)) {
        throw new SearchParserException("Missing close parenthesis after open parenthesis.",
            SearchParserException.MessageKeys.MISSING_CLOSE);
      }
      return expr;
    } else if (tokenizer.next(TokenKind.NotOperatorSearch)) {
      return processNot(tokenizer);
    } else if (tokenizer.next(TokenKind.Word)) {
      return new SearchTermImpl(tokenizer.getText());
    } else if (tokenizer.next(TokenKind.Phrase)) {
      return processPhrase(tokenizer);
    } else {
      throw new SearchParserException("Expected PHRASE or WORD not found.",
          SearchParserException.MessageKeys.EXPECTED_DIFFERENT_TOKEN, "PHRASE, WORD", "");
    }
  }

  private SearchExpression processNot(UriTokenizer tokenizer) throws SearchParserException {
    if (tokenizer.next(TokenKind.Word)) {
      return new SearchUnaryImpl(new SearchTermImpl(tokenizer.getText()));
    } else if (tokenizer.next(TokenKind.Phrase)) {
      return new SearchUnaryImpl(processPhrase(tokenizer));
    } else {
      throw new SearchParserException("NOT must be followed by a term.",
          SearchParserException.MessageKeys.INVALID_NOT_OPERAND, "");
    }
  }

  private SearchTerm processPhrase(UriTokenizer tokenizer) {
    final String literal = tokenizer.getText();
    return new SearchTermImpl(literal.substring(1, literal.length() - 1)
        .replace("\\\"", "\"")
        .replace("\\\\", "\\"));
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
