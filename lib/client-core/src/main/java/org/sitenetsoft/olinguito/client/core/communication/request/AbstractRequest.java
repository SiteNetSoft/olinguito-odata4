/*
 * Copyright 2014 The Apache Software Foundation.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Copyright 2026 SiteNetSoft - Code quality improvements
 * Copyright 2026 SiteNetSoft - Replaced Apache HTTP types with OData abstractions
 * Copyright 2026 SiteNetSoft - Modernized instanceof to pattern matching
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): service-root check stops at a segment boundary
 */
package org.sitenetsoft.olinguito.client.core.communication.request;

import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.communication.ODataClientErrorException;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpRequest;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpResponse;
import org.sitenetsoft.olinguito.client.core.communication.header.ODataErrorResponseChecker;
import org.sitenetsoft.olinguito.commons.api.ex.ODataRuntimeException;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class AbstractRequest {

  /**
   * Logger.
   */
  protected static final Logger LOG = LoggerFactory.getLogger(AbstractRequest.class);

  protected void checkRequest(final ODataClient odataClient, final ODataHttpRequest request) {
    // If using an Edm enabled client, checks that the cached service root matches the request URI
    if (odataClient instanceof EdmEnabledODataClient edmClient
            && !isUnderServiceRoot(request.getURI().toASCIIString(), edmClient.getServiceRoot())) {

      throw new IllegalArgumentException(
              "The current request URI %s does not match the configured service root %s".formatted(
                      request.getURI().toASCIIString(),
                      edmClient.getServiceRoot()));
    }
  }

  /**
   * Whether the request URI is the service root or below it. A plain prefix test is not enough:
   * root {@code https://svc.example.com} is a prefix of {@code https://svc.example.com.other.net/x}
   * (another host) and root {@code https://h/odata} of {@code https://h/odata-admin/x}.
   */
  static boolean isUnderServiceRoot(final String requestUri, final String serviceRoot) {
    if (serviceRoot == null || !requestUri.startsWith(serviceRoot)) {
      return false;
    }
    if (requestUri.length() == serviceRoot.length() || serviceRoot.endsWith("/")) {
      return true;
    }
    final char next = requestUri.charAt(serviceRoot.length());
    return next == '/' || next == '?' || next == '#';
  }

  protected void checkResponse(
          final ODataClient odataClient, final ODataHttpResponse response, final String accept) {

    if (response.getStatusCode() >= 400) {
      final ContentType contentType = determineContentType(response, accept);
      final ODataRuntimeException exception = ODataErrorResponseChecker.checkResponse(
              odataClient,
              response.getStatusCode(),
              response.getReasonPhrase(),
              response.getBody(),
              contentType);
      if (exception instanceof ODataClientErrorException clientError) {
        clientError.setHeaderInfo(response.getHeaders());
      }
      throw exception;
    }
  }

  private static ContentType determineContentType(ODataHttpResponse response, String accept) {
    final String ct = response.getContentType();
    if (ct == null || ct.isBlank()) {
      return ContentType.fromAcceptHeader(accept);
    }
    try {
      return ContentType.create(ct);
    } catch (Exception exception) {
      return ContentType.JSON;
    }
  }

}
