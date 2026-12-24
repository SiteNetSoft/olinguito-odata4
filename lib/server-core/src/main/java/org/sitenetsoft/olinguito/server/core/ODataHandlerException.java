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
 * Copyright 2026 SiteNetSoft - Tier 5 Wave 1 Task 6: added INVALID_QUERY_BODY_CONTENT_TYPE
 * message key for OData 4.01 POST /$query (URL Conventions section 4.17)
 * Copyright 2026 SiteNetSoft - request path review: a 405 carries the methods the resource allows
 */
package org.sitenetsoft.olinguito.server.core;

import java.io.Serial;
import java.util.List;

import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;
import org.sitenetsoft.olinguito.server.api.ODataLibraryException;

/** Exception thrown during basic request handling. */
public class ODataHandlerException extends ODataLibraryException {
  @Serial
  private static final long serialVersionUID = -907752788975531134L;

  public static enum MessageKeys implements MessageKey {
    /** parameters: HTTP method, HTTP method */
    AMBIGUOUS_XHTTP_METHOD,
    /** parameter: HTTP method */
    INVALID_HTTP_METHOD,
    /** parameter: HTTP method */
    HTTP_METHOD_NOT_ALLOWED,
    /** parameter: processor interface */
    PROCESSOR_NOT_IMPLEMENTED,
    /** no parameter */
    FUNCTIONALITY_NOT_IMPLEMENTED,
    /** no parameter */
    MISSING_CONTENT_TYPE,
    /** parameter: content type */
    UNSUPPORTED_CONTENT_TYPE,
    /** parameter: content type */
    INVALID_CONTENT_TYPE,
    /** parameter: the supported version (never the requested one) */
    ODATA_VERSION_NOT_SUPPORTED,
    /** parameter: prefer header */
    INVALID_PREFER_HEADER,
    /** invalid payload */
    INVALID_PAYLOAD,
    /** no parameter */
    INVALID_QUERY_BODY_CONTENT_TYPE;

    @Override
    public String getKey() {
      return name();
    }
  }

  private transient List<HttpMethod> allowedMethods = List.of();

  public ODataHandlerException(final String developmentMessage, final MessageKey messageKey,
      final String... parameters) {
    super(developmentMessage, messageKey, parameters);
  }

  public ODataHandlerException(final String developmentMessage, final Throwable cause, final MessageKey messageKey,
      final String... parameters) {
    super(developmentMessage, cause, messageKey, parameters);
  }

  /**
   * Records the methods the target resource supports, for the <code>Allow</code> header that RFC 9110
   * section 15.5.6 requires on a 405 response.
   *
   * @param methods the allowed methods, in the order they are listed
   * @return this exception
   */
  public ODataHandlerException setAllowedMethods(final HttpMethod... methods) {
    allowedMethods = List.of(methods);
    return this;
  }

  /** @return the methods the target resource allows; empty when not recorded */
  public List<HttpMethod> getAllowedMethods() {
    return allowedMethods == null ? List.of() : allowedMethods;
  }

  @Override
  protected String getBundleName() {
    return DEFAULT_SERVER_BUNDLE_NAME;
  }
}
