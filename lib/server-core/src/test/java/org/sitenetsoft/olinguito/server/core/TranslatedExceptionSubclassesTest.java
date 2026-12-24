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
 * Copyright 2026 SiteNetSoft - Reduced test method visibility
 * Copyright 2026 SiteNetSoft - request path review: messages built from request headers do not echo them
 */
package org.sitenetsoft.olinguito.server.core;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.Formatter;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

import org.sitenetsoft.olinguito.server.api.ODataLibraryException;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerException;
import org.sitenetsoft.olinguito.server.core.uri.parser.UriParserSemanticException;
import org.sitenetsoft.olinguito.server.core.uri.parser.UriParserSyntaxException;
import org.sitenetsoft.olinguito.server.core.uri.validator.UriValidationException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Generic test for all exceptions which inherit from ODataTranslatedException
 * if their MessageKeys are available in the resource bundle and the parameters are replaced.
 */
class TranslatedExceptionSubclassesTest {

  private final Properties properties;

  public TranslatedExceptionSubclassesTest() throws IOException {
    properties = new Properties();
    properties.load(Thread.currentThread().getContextClassLoader()
        .getResourceAsStream("server-core-exceptions-i18n.properties"));
    Locale.setDefault(Locale.ENGLISH);
  }

  @Test
  void messageKeysValid() throws Exception {
    testException(ODataHandlerException.class, ODataHandlerException.MessageKeys.values());
    testException(UriParserSemanticException.class, UriParserSemanticException.MessageKeys.values());
    testException(UriParserSyntaxException.class, UriParserSyntaxException.MessageKeys.values());
    testException(ContentNegotiatorException.class, ContentNegotiatorException.MessageKeys.values());
    testException(SerializerException.class, SerializerException.MessageKeys.values());
    testException(UriValidationException.class, UriValidationException.MessageKeys.values());
    testException(UriParserSyntaxException.class, UriParserSyntaxException.MessageKeys.values());
  }

  private void testException(final Class<? extends ODataLibraryException> clazz,
      final ODataLibraryException.MessageKey[] messageKeys) throws Exception {

    for (ODataLibraryException.MessageKey messageKey : messageKeys) {
      String propKey = clazz.getSimpleName() + "." + messageKey.toString();
      String value = properties.getProperty(propKey);
      Assertions.assertNotNull(value, "No value found for message key '" + propKey + "'");
      //
      int paraCount = countParameters(value);
      Constructor<? extends ODataLibraryException> ctor =
          clazz.getConstructor(String.class, ODataLibraryException.MessageKey.class, String[].class);
      String[] paras = new String[paraCount];
      for (int i = 0; i < paras.length; i++) {
        paras[i] = "470" + i;
      }
      String developerMessage = UUID.randomUUID().toString();
      ODataLibraryException e = ctor.newInstance(developerMessage, messageKey, paras);
      try {
        throw e;
      } catch (ODataLibraryException translatedException) {
        Formatter formatter = new Formatter();
        String formattedValue = formatter.format(value, (Object[]) paras).toString();
        formatter.close();
        Assertions.assertEquals(formattedValue, translatedException.getTranslatedMessage(null).getMessage());
        Assertions.assertEquals(formattedValue, translatedException.getLocalizedMessage());
        Assertions.assertEquals(developerMessage, translatedException.getMessage());
      }
    }
  }

  private int countParameters(final String value) {
    char[] chars = value.toCharArray();
    int count = 0;
    for (char aChar : chars) {
      if (aChar == '%') {
        count++;
      }
    }
    return count;
  }

  /**
   * Messages whose parameters come from request headers (Accept, Accept-Charset, Content-Type,
   * X-HTTP-Method) or from <code>$format</code> must not reflect those values into an error body.
   */
  @Test
  void headerDerivedMessagesDoNotEchoTheirParameters() {
    final String hostile = "<x-echo-4711>";
    final ODataLibraryException[] exceptions = {
        new ODataHandlerException("dev", ODataHandlerException.MessageKeys.AMBIGUOUS_XHTTP_METHOD, hostile, hostile),
        new ODataHandlerException("dev", ODataHandlerException.MessageKeys.INVALID_HTTP_METHOD, hostile),
        new ODataHandlerException("dev", ODataHandlerException.MessageKeys.UNSUPPORTED_CONTENT_TYPE, hostile),
        new ODataHandlerException("dev", ODataHandlerException.MessageKeys.INVALID_CONTENT_TYPE, hostile),
        new ContentNegotiatorException("dev", ContentNegotiatorException.MessageKeys.UNSUPPORTED_ACCEPT_TYPES,
            hostile),
        new ContentNegotiatorException("dev", ContentNegotiatorException.MessageKeys.UNSUPPORTED_CONTENT_TYPE,
            hostile),
        new ContentNegotiatorException("dev", ContentNegotiatorException.MessageKeys.UNSUPPORTED_FORMAT_OPTION,
            hostile),
        new ContentNegotiatorException("dev", ContentNegotiatorException.MessageKeys.UNSUPPORTED_ACCEPT_CHARSET,
            hostile),
        new ContentNegotiatorException("dev",
            ContentNegotiatorException.MessageKeys.UNSUPPORTED_ACCEPT_HEADER_CHARSET, hostile),
        new AcceptHeaderContentNegotiatorException("dev",
            AcceptHeaderContentNegotiatorException.MessageKeys.UNSUPPORTED_ACCEPT_TYPES, hostile),
        new AcceptHeaderContentNegotiatorException("dev",
            AcceptHeaderContentNegotiatorException.MessageKeys.UNSUPPORTED_FORMAT_OPTION, hostile),
        new AcceptHeaderContentNegotiatorException("dev",
            AcceptHeaderContentNegotiatorException.MessageKeys.UNSUPPORTED_ACCEPT_CHARSET_HEADER_OPTIONS, hostile),
        new AcceptHeaderContentNegotiatorException("dev",
            AcceptHeaderContentNegotiatorException.MessageKeys.UNSUPPORTED_ACCEPT_HEADER_CHARSET, hostile),
        new UriParserSyntaxException("dev",
            UriParserSyntaxException.MessageKeys.WRONG_VALUE_FOR_SYSTEM_QUERY_OPTION_FORMAT, hostile)
    };
    for (final ODataLibraryException e : exceptions) {
      final String message = e.getTranslatedMessage(Locale.ENGLISH).getMessage();
      Assertions.assertFalse(message.contains(hostile), e.getMessageKey() + ": " + message);
      Assertions.assertFalse(message.startsWith("Missing"), e.getMessageKey() + ": " + message);
    }
  }
}
