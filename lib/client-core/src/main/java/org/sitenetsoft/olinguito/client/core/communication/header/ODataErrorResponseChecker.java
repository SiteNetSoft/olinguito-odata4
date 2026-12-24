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
 * Copyright 2026 SiteNetSoft - Fixed deprecated API usages
 * Copyright 2026 SiteNetSoft - Replaced Apache StatusLine with statusCode/reasonPhrase
 * Copyright 2026 SiteNetSoft - OLINGO-1542: Preserve ODataError in
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): bounded error body read
 * server error responses
 */
package org.sitenetsoft.olinguito.client.core.communication.header;

import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.communication.ODataClientErrorException;
import org.sitenetsoft.olinguito.client.api.communication.ODataServerErrorException;
import org.sitenetsoft.olinguito.client.api.serialization.ODataDeserializerException;
import org.sitenetsoft.olinguito.commons.api.ex.ODataError;
import org.sitenetsoft.olinguito.commons.api.ex.ODataRuntimeException;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class ODataErrorResponseChecker {

  protected static final Logger LOG = LoggerFactory.getLogger(ODataErrorResponseChecker.class);

  /**
   * Largest error response body read into memory (1 MiB). A longer body is not parsed: the
   * exception carries the status, the reason phrase and the first {@value} bytes.
   */
  public static final int MAX_ERROR_BODY_BYTES = 1024 * 1024;

  /**
   * Reads at most {@link #MAX_ERROR_BODY_BYTES} + 1 bytes, so that callers can tell a body that
   * was cut off; the rest of the stream is left unread and released when the response is closed.
   */
  private static byte[] readBounded(final InputStream entity) throws IOException {
    return entity.readNBytes(MAX_ERROR_BODY_BYTES + 1);
  }

  private static ODataError getGenericError(final int code, final String errorMsg) {
    final ODataError error = new ODataError();
    error.setCode(String.valueOf(code));
    error.setMessage(errorMsg);
    return error;
  }

  public static ODataRuntimeException checkResponse(
      final ODataClient odataClient, final int statusCode, final String reasonPhrase,
      final InputStream entity, final ContentType contentType) {

    ODataRuntimeException result;
    InputStream entityForException = null;

    if (entity == null) {
      result = new ODataClientErrorException(statusCode, reasonPhrase);
    } else {

      ODataError error = new ODataError();
      if (!contentType.isCompatible(ContentType.TEXT_PLAIN)) {
        try {
          final byte[] bytes = readBounded(entity);
          entityForException = new ByteArrayInputStream(bytes, 0, Math.min(bytes.length, MAX_ERROR_BODY_BYTES));
          if (bytes.length > MAX_ERROR_BODY_BYTES) {
            // Not parsed: a hostile or broken server must not make the client buffer without end
            error = getGenericError(statusCode, reasonPhrase);
          } else {
            error = odataClient.getReader().readError(new ByteArrayInputStream(bytes), contentType);
          }
          if (error != null) {
            Map<String, String> innerError = error.getInnerError();
            if (innerError != null) {
              final String detail = innerError.get("internalexception") != null
                  ? innerError.get("internalexception") : innerError.get("message");
              if (detail != null) {
                error.setMessage(error.getMessage() + detail);
              }
            }
          }
        } catch (final RuntimeException | ODataDeserializerException | IOException e) {
          LOG.warn("Error deserializing error response", e);
          error = getGenericError(statusCode, reasonPhrase);
        }
      } else {
        error.setCode(String.valueOf(statusCode));
        error.setTarget(reasonPhrase);
        try {
          final byte[] bytes = readBounded(entity);
          error.setMessage(new String(bytes, 0, Math.min(bytes.length, MAX_ERROR_BODY_BYTES),
              StandardCharsets.UTF_8));
        } catch (IOException e) {
          LOG.warn("Error deserializing error response", e);
          error = getGenericError(statusCode, reasonPhrase);
        }
      }

      if (statusCode >= 500) {
        result = new ODataServerErrorException(statusCode, reasonPhrase, error, entityForException);
      } else {
        result = new ODataClientErrorException(statusCode, reasonPhrase, error, entityForException);
      }
    }

    return result;
  }

  private ODataErrorResponseChecker() {
    // private constructor for static utility class
  }
}
