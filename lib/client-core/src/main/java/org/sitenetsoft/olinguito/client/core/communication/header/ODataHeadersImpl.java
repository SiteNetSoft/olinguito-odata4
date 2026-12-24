/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): reject CR/LF/NUL in header values, non-token names
 */
package org.sitenetsoft.olinguito.client.core.communication.header;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;

import org.sitenetsoft.olinguito.client.api.communication.header.ODataHeaders;

public class ODataHeadersImpl implements ODataHeaders {

  /**
   * OData request/response header key/value pairs.
   */
  private final Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

  /**
   * Sets a header. The name must be an RFC 9110 token and the value must not contain CR, LF or
   * NUL: header values reach a batch request body verbatim ({@code name: value CRLF}), so a line
   * break in a caller-supplied value would inject headers or whole batch parts.
   *
   * @throws IllegalArgumentException if the name is not a token or the value contains CR, LF or NUL
   */
  @Override
  public ODataHeaders setHeader(final String name, final String value) {
    checkName(name);
    checkValue(name, value);
    headers.put(name, value);
    return this;
  }

  static void checkName(final String name) {
    if (name == null || name.isEmpty()) {
      throw new IllegalArgumentException("Header name must not be empty");
    }
    for (int i = 0; i < name.length(); i++) {
      if (!isTokenChar(name.charAt(i))) {
        throw new IllegalArgumentException("Header name contains an invalid character at index " + i);
      }
    }
  }

  static void checkValue(final String name, final String value) {
    if (value == null) {
      return;
    }
    for (int i = 0; i < value.length(); i++) {
      final char c = value.charAt(i);
      if (c == '\r' || c == '\n' || c == '\0') {
        throw new IllegalArgumentException(
            "Value of header " + name + " contains a CR, LF or NUL character at index " + i);
      }
    }
  }

  private static boolean isTokenChar(final char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
        || "!#$%&'*+-.^_`|~".indexOf(c) >= 0;
  }

  @Override
  public String getHeader(final String name) {
    return headers.get(name);
  }

  @Override
  public String removeHeader(final String name) {
    return headers.remove(name);
  }

  @Override
  public Collection<String> getHeaderNames() {
    return headers.keySet();
  }
}
