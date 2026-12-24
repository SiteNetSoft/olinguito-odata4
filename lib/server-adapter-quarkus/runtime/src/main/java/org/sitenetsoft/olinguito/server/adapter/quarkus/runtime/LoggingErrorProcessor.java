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
 */
package org.sitenetsoft.olinguito.server.adapter.quarkus.runtime;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.jboss.logging.Logger;

import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.commons.api.http.HttpHeader;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ODataResponse;
import org.sitenetsoft.olinguito.server.api.ODataServerError;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.api.processor.DefaultProcessor;
import org.sitenetsoft.olinguito.server.api.processor.ErrorProcessor;

/**
 * Error processor that keeps server faults out of response bodies.
 * <p>
 * For status 500 the client gets a fixed OData error body. The core handler already logs the cause of
 * every 500 at ERROR, so this processor logs it again only at DEBUG. Every other status (including
 * 501 Not Implemented) is handled by the library's default error processor. An application
 * {@code ErrorProcessor} (for example one extending {@code DefaultProcessor}) registered later wins over
 * this one; the core still masks the message of an unexpected exception in that case.
 */
public class LoggingErrorProcessor implements ErrorProcessor {

    private static final Logger LOG = Logger.getLogger(LoggingErrorProcessor.class);

    private final DefaultProcessor delegate = new DefaultProcessor();

    @Override
    public void init(OData odata, ServiceMetadata serviceMetadata) {
        delegate.init(odata, serviceMetadata);
    }

    @Override
    public void processError(ODataRequest request, ODataResponse response, ODataServerError serverError,
            ContentType responseFormat) {
        if (serverError.getStatusCode() != 500) {
            delegate.processError(request, response, serverError, responseFormat);
            return;
        }
        Exception cause = serverError.getException();
        if (cause != null) {
            LOG.debug("OData request failed with a server error", cause);
        } else {
            LOG.debug("OData request failed with a server error (no exception attached)");
        }
        response.setStatusCode(serverError.getStatusCode());
        response.setHeader(HttpHeader.CONTENT_TYPE, "application/json;charset=UTF-8");
        response.setContent(new ByteArrayInputStream(
                VertxODataHandler.errorBody(VertxODataHandler.CODE_SERVER_ERROR,
                        VertxODataHandler.MSG_SERVER_ERROR).getBytes(StandardCharsets.UTF_8)));
    }
}
