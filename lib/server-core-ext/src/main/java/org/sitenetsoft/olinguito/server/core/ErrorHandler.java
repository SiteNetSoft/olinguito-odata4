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
 * Copyright 2026 SiteNetSoft - Final review: 5xx causes logged, no exception text in error bodies
 */
package org.sitenetsoft.olinguito.server.core;

import java.io.ByteArrayInputStream;

import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.commons.api.http.HttpHeader;
import org.sitenetsoft.olinguito.commons.api.http.HttpStatusCode;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ODataApplicationException;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ODataResponse;
import org.sitenetsoft.olinguito.server.api.ODataServerError;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.api.deserializer.DeserializerException;
import org.sitenetsoft.olinguito.server.api.deserializer.batch.BatchDeserializerException;
import org.sitenetsoft.olinguito.server.api.serializer.ODataSerializer;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerException;
import org.sitenetsoft.olinguito.server.core.responses.ErrorResponse;
import org.sitenetsoft.olinguito.server.core.uri.parser.UriParserException;
import org.sitenetsoft.olinguito.server.core.uri.parser.UriParserSemanticException;
import org.sitenetsoft.olinguito.server.core.uri.parser.UriParserSyntaxException;
import org.sitenetsoft.olinguito.server.core.uri.validator.UriValidationException;

public class ErrorHandler {
  private static final System.Logger LOG = System.getLogger(ErrorHandler.class.getName());

  /** Body sent when the error processor itself fails; never carries exception text. */
  static final String ERROR_PROCESSING_FAILED_BODY =
      "{\"error\":{\"code\":null,\"message\":\"An unexpected exception occurred during error processing.\"}}";

  private final OData odata;
  private final ServiceHandler handler;
  private final ContentType contentType;
  private final ServiceMetadata metadata;
  
  public ErrorHandler(OData odata, ServiceMetadata metadata,
      ServiceHandler handler, ContentType contentType) {
    this.odata = odata;
    this.handler = handler;
    this.contentType = contentType;
    this.metadata = metadata;
  }

  public void handleException(Exception e, ODataRequest request, ODataResponse response) {
    final ODataServerError serverError = createServerError(e);
    logError(serverError, e);
    handleServerError(request, response, serverError);
  }

  private static ODataServerError createServerError(final Exception e) {
    if (e instanceof UriValidationException uriValidationException) {
      return ODataExceptionHelper.createServerErrorObject(uriValidationException, null);
    } else if(e instanceof UriParserSemanticException uriParserSemanticException) {
      return ODataExceptionHelper.createServerErrorObject(uriParserSemanticException, null);
    } else if(e instanceof UriParserSyntaxException uriParserSyntaxException) {
      return ODataExceptionHelper.createServerErrorObject(uriParserSyntaxException, null);
    } else if(e instanceof UriParserException uriParserException) {
      return ODataExceptionHelper.createServerErrorObject(uriParserException, null);
    } else if(e instanceof ContentNegotiatorException contentNegotiatorException) {
      return ODataExceptionHelper.createServerErrorObject(contentNegotiatorException, null);
    } else if(e instanceof SerializerException serializerException) {
      return ODataExceptionHelper.createServerErrorObject(serializerException, null);
    } else if(e instanceof BatchDeserializerException batchDeserializerException) {
      return ODataExceptionHelper.createServerErrorObject(batchDeserializerException, null);
    } else if(e instanceof DeserializerException deserializerException) {
      return ODataExceptionHelper.createServerErrorObject(deserializerException, null);
    } else if(e instanceof ODataHandlerException oDataHandlerException) {
      return ODataExceptionHelper.createServerErrorObject(oDataHandlerException, null);
    } else if(e instanceof ODataApplicationException oDataApplicationException) {
      return ODataExceptionHelper.createServerErrorObject(oDataApplicationException);
    } else {
      return ODataExceptionHelper.createServerErrorObject(e);
    }
  }

  void handleServerError(final ODataRequest request, final ODataResponse response,
      final ODataServerError serverError) {
    try {
      ODataSerializer serializer = this.odata.createSerializer(this.contentType);
      ErrorResponse errorResponse = new ErrorResponse(this.metadata, serializer, this.contentType, response);
      handler.processError(serverError, errorResponse);
    } catch (Exception e) {
      // This should never happen but to be sure we have this catch here
      // to prevent sending a stacktrace or exception text to a client.
      LOG.log(System.Logger.Level.ERROR, "OData error processing failed", e);
      final String responseContent = ERROR_PROCESSING_FAILED_BODY;
      response.setContent(new ByteArrayInputStream(responseContent.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
      response.setStatusCode(HttpStatusCode.INTERNAL_SERVER_ERROR.getStatusCode());
      response.setHeader(HttpHeader.CONTENT_TYPE,
          ContentType.APPLICATION_JSON.toContentTypeString());
    }
  }

  /**
   * Same rule as the core request handler: unexpected server errors (5xx except 501) are logged at
   * ERROR with the cause, because the error body sent to the client carries only a fixed message.
   * Client errors are logged at DEBUG.
   */
  private static void logError(final ODataServerError serverError, final Exception exception) {
    final int status = serverError.getStatusCode();
    if (status >= HttpStatusCode.INTERNAL_SERVER_ERROR.getStatusCode()
        && status != HttpStatusCode.NOT_IMPLEMENTED.getStatusCode()) {
      LOG.log(System.Logger.Level.ERROR, "OData request failed with status " + status, exception);
    } else if (LOG.isLoggable(System.Logger.Level.DEBUG)) {
      LOG.log(System.Logger.Level.DEBUG, "OData request rejected with status " + status, exception);
    }
  }
}
