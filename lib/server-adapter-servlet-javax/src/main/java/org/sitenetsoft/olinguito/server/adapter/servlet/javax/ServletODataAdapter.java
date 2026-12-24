/*
 * Copyright 2026 SiteNetSoft
 * Copyright 2026 SiteNetSoft - Port OLINGO-1163/OLINGO-1422: delegate URI extraction to RequestUriResolver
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
package org.sitenetsoft.olinguito.server.adapter.servlet.javax;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.sitenetsoft.olinguito.commons.api.http.HttpHeader;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;
import org.sitenetsoft.olinguito.server.api.ODataContent;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ODataRequestHandler;
import org.sitenetsoft.olinguito.server.api.ODataResponse;
import org.sitenetsoft.olinguito.server.core.RequestUriResolver;

/**
 * Servlet-based adapter that maps HttpServletRequest/Response
 * to ODataRequest/ODataResponse and delegates to the core handler.
 * <p>
 * This lives in server-adapter-servlet so that server-core
 * remains HTTP/servlet-agnostic.
 */
public final class ServletODataAdapter implements ODataServletHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ServletODataAdapter.class);

    /**
     * Attribute name used by Spring-based apps to store the request mapping.
     * Mirrors the old ODataHttpHandlerImpl behavior for compatibility.
     */
    private static final String REQUEST_MAPPING_ATTR = "requestMapping";
    private static final int COPY_BUFFER_SIZE = 8192;

    private static final String CODE_SERVER_ERROR = "ServerError";
    private static final String CODE_BAD_REQUEST = "BadRequest";
    private static final String CODE_METHOD_NOT_ALLOWED = "MethodNotAllowed";
    private static final String MSG_SERVER_ERROR = "Internal server error";

    private final ODataRequestHandler core;

    /**
     * Number of leading path segments that belong to the "service resolution"
     * part (see old ODataHttpHandlerImpl semantics).
     */
    private volatile int split = 0;

    /** Set on the first request; {@link #setSplit(int)} is rejected afterwards. */
    private volatile boolean started = false;

    public ServletODataAdapter(ODataRequestHandler core) {
        this.core = core;
    }

    @Override
    public void setSplit(int split) {
        if (started) {
            throw new IllegalStateException("split cannot be changed after the first request has been processed");
        }
        this.split = split;
        core.setSplit(split);
    }

    @Override
    public void process(HttpServletRequest req, HttpServletResponse resp) {
        started = true;
        ODataRequest odReq = new ODataRequest();

        try {
            // Body & protocol
            odReq.setBody(req.getInputStream());
            odReq.setProtocol(req.getProtocol());

            // HTTP method (GET, POST, etc., including X-HTTP-Method override)
            try {
                odReq.setMethod(extractMethod(req));
            } catch (RejectedRequestException e) {
                // Fixed, non-echoing message; never reflect request data
                sendError(resp, e.status, e.code, e.getMessage());
                return;
            }

            // Headers
            copyHeaders(odReq, req);

            // URI information (base URI, OData path, query, service resolution)
            fillUriInformation(odReq, req, split);

            // Delegate to the core handler
            ODataResponse odResp = core.process(odReq);

            if (odResp == null) {
                resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return;
            }

            // HTTP status
            int statusCode = odResp.getStatusCode();
            if (statusCode > 0) {
                resp.setStatus(statusCode);
            }

            // Response headers
            Map<String, List<String>> responseHeaders = odResp.getAllHeaders();
            if (responseHeaders != null) {
                for (Map.Entry<String, List<String>> header : responseHeaders.entrySet()) {
                    String name = header.getKey();
                    for (String value : header.getValue()) {
                        if (HttpHeader.CONTENT_TYPE.equalsIgnoreCase(name)) {
                            // For Content-Type we want a single, canonical value.
                            resp.setHeader(name, value);
                            // Also tell the container, in case it cares.
                            resp.setContentType(value);
                        } else {
                            // For all other headers, keep multi-value behavior.
                            resp.addHeader(name, value);
                        }
                    }
                }
            }

            // Response body: check both InputStream content and ODataContent (for streaming)
            InputStream content = odResp.getContent();
            ODataContent odataContent = odResp.getODataContent();

            if (content != null) {
                try (InputStream in = content;
                     OutputStream out = resp.getOutputStream()) {

                    byte[] buffer = new byte[COPY_BUFFER_SIZE];
                    int len;
                    while ((len = in.read(buffer)) != -1) {
                        out.write(buffer, 0, len);
                    }
                    out.flush();
                }
            } else if (odataContent != null) {
                // Streaming content - write via ODataContent
                writeODataContent(odataContent, resp);
            }

        } catch (IOException e) {
            // If something goes wrong at servlet I/O level, surface as 500 (detail only in the log)
            LOG.error("I/O error while processing OData request", e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, CODE_SERVER_ERROR, MSG_SERVER_ERROR);
        } catch (RuntimeException e) {
            LOG.error("Unexpected error while processing OData request", e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, CODE_SERVER_ERROR, MSG_SERVER_ERROR);
        }
    }

    /**
     * Write an OData error body with a fixed message. Callers must never pass request
     * data or exception messages as {@code message}.
     */
    private static void sendError(HttpServletResponse resp, int status, String code, String message) {
        try {
            resp.setStatus(status);
            resp.setContentType("application/json;charset=UTF-8");
            PrintWriter writer = resp.getWriter();
            writer.write("{\"error\":{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}}");
            writer.flush();
        } catch (IOException | RuntimeException ex) {
            LOG.debug("Failed to send error response", ex);
        }
    }

    /** Request rejected with a fixed, non-echoing message. */
    private static final class RejectedRequestException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final int status;
        private final String code;

        RejectedRequestException(int status, String code, String message) {
            super(message, null, false, false);
            this.status = status;
            this.code = code;
        }
    }

    // ------------------------------------------------------------------------
    // Helper methods (ported from the old ODataHttpHandlerImpl, but
    // kept local and servlet-only so core remains HTTP-agnostic.
    // ------------------------------------------------------------------------

    /**
     * Determine the effective HTTP method, taking into account
     * X-HTTP-Method / X-HTTP-Method-Override for tunneling.
     * Throws {@link RejectedRequestException} (fixed message) on invalid input.
     */
    private static HttpMethod extractMethod(final HttpServletRequest httpRequest) {
        HttpMethod httpRequestMethod;
        try {
            httpRequestMethod = HttpMethod.valueOf(httpRequest.getMethod());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new RejectedRequestException(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    CODE_METHOD_NOT_ALLOWED, "Unsupported HTTP method");
        }

        String xHttpMethod = httpRequest.getHeader(HttpHeader.X_HTTP_METHOD);
        String xHttpMethodOverride = httpRequest.getHeader(HttpHeader.X_HTTP_METHOD_OVERRIDE);

        if (xHttpMethod == null && xHttpMethodOverride == null) {
            return httpRequestMethod;
        }
        if (httpRequestMethod != HttpMethod.POST) {
            throw new RejectedRequestException(HttpServletResponse.SC_BAD_REQUEST,
                    CODE_BAD_REQUEST, "X-HTTP-Method is only allowed with POST");
        }
        if (xHttpMethod != null && xHttpMethodOverride != null
                && !xHttpMethod.trim().equalsIgnoreCase(xHttpMethodOverride.trim())) {
            throw new RejectedRequestException(HttpServletResponse.SC_BAD_REQUEST,
                    CODE_BAD_REQUEST, "Conflicting X-HTTP-Method headers");
        }
        String value = xHttpMethod != null ? xHttpMethod : xHttpMethodOverride;
        try {
            return HttpMethod.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new RejectedRequestException(HttpServletResponse.SC_BAD_REQUEST,
                    CODE_BAD_REQUEST, "Invalid X-HTTP-Method value");
        }
    }

    /**
     * Copy servlet headers into the ODataRequest, preserving multivalued headers.
     */
    private static void copyHeaders(final ODataRequest odRequest, final HttpServletRequest req) {
        Enumeration<String> headerNames = req.getHeaderNames();
        if (headerNames == null) {
            return;
        }

        while (headerNames.hasMoreElements()) {
            final String headerName = headerNames.nextElement();
            final List<String> headerValues = Collections.list(req.getHeaders(headerName));
            odRequest.addHeader(headerName, headerValues);
        }
    }

    /**
     * Fill URI-related information on the ODataRequest:
     *  - rawRequestUri
     *  - rawBaseUri
     *  - rawODataPath
     *  - rawServiceResolutionUri
     *  - rawQueryPath
     * <p>
     * Matches the behavior of the original ODataHttpHandlerImpl.
     */
    private static void fillUriInformation(final ODataRequest odRequest,
                                           final HttpServletRequest httpRequest,
                                           final int split) {
        // Delegate to the shared resolver so the servlet/context-path extraction (and its
        // hostname-collision fix, OLINGO-1163 / OLINGO-1422) lives in one place.
        RequestUriResolver.fillUriInformation(
                odRequest,
                httpRequest.getRequestURL().toString(),
                httpRequest.getRequestURI(),
                httpRequest.getQueryString(),
                httpRequest.getContextPath(),
                httpRequest.getServletPath(),
                httpRequest.getAttribute(REQUEST_MAPPING_ATTR),
                split);
    }

    /**
     * Write ODataContent (streaming content) to the servlet response.
     */
    private static void writeODataContent(ODataContent content, HttpServletResponse resp) throws IOException {
        OutputStream outputStream = resp.getOutputStream();
        try (WritableByteChannel channel = Channels.newChannel(outputStream)) {
            content.write(channel);
        }
        outputStream.flush();
    }
}
