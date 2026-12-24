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
 * Copyright 2026 SiteNetSoft - Removed unnecessary boxing and modernized length checks
 * Copyright 2026 SiteNetSoft - Final review: replaced-500 log line at DEBUG
 */
package org.sitenetsoft.olinguito.server.adapter.quarkus.runtime;

import io.vertx.core.Handler;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.net.HostAndPort;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.RoutingContext;

import org.jboss.logging.Logger;

import org.sitenetsoft.olinguito.commons.api.http.HttpHeader;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;
import org.sitenetsoft.olinguito.server.api.ODataContent;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ODataRequestHandler;
import org.sitenetsoft.olinguito.server.api.ODataResponse;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.debug.DebugInformation;
import org.sitenetsoft.olinguito.server.api.debug.DebugSupport;
import org.sitenetsoft.olinguito.server.api.debug.DefaultDebugSupport;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Vert.x route handler that bridges between Vert.x RoutingContext
 * and the OData request/response model.
 */
public class VertxODataHandler implements Handler<RoutingContext> {

    private static final Logger LOG = Logger.getLogger(VertxODataHandler.class);

    static final String CODE_SERVER_ERROR = "ServerError";
    static final String CODE_BAD_REQUEST = "BadRequest";
    static final String CODE_METHOD_NOT_ALLOWED = "MethodNotAllowed";
    static final String MSG_SERVER_ERROR = "Internal server error";
    static final String MSG_DELETE_BODY = "DELETE must not carry a body";

    private final ODataRequestHandler odataHandler;
    private final String basePath;
    private final int split;
    private final String rootPath;
    private final boolean trustForwardedAuthority;
    private final boolean debug;

    public VertxODataHandler(ODataRequestHandler odataHandler, String basePath, int split) {
        this(odataHandler, basePath, split, "", false, false, false);
    }

    /**
     * @param odataHandler    the OData core handler
     * @param basePath        the service path below the HTTP root path
     * @param split           number of leading path segments forming the service resolution URI
     * @param rootPath        the value of {@code quarkus.http.root-path}
     * @param proxyForwarding whether {@code quarkus.http.proxy.proxy-address-forwarding} is on
     * @param forwardedHost   whether {@code quarkus.http.proxy.enable-forwarded-host} is on. Only when both
     *                        are on does Quarkus rewrite the authority from the {@code X-Forwarded-*}
     *                        headers, and only then is {@code authority()} used. Production deployments
     *                        should also set {@code quarkus.http.proxy.trusted-proxies}.
     * @param debug           whether {@code ?odata-debug=} is honoured
     */
    public VertxODataHandler(ODataRequestHandler odataHandler, String basePath, int split,
            String rootPath, boolean proxyForwarding, boolean forwardedHost, boolean debug) {
        this.odataHandler = odataHandler;
        this.basePath = normalizePath(basePath);
        this.split = split;
        this.rootPath = normalizePath(rootPath);
        this.trustForwardedAuthority = proxyForwarding && forwardedHost;
        this.debug = debug;
        this.odataHandler.setSplit(split);
    }

    @Override
    public void handle(RoutingContext ctx) {
        HttpServerRequest vertxRequest = ctx.request();

        // The body has been read by the BodyHandler registered ahead of this route (see ODataProcessor).
        Buffer body = ctx.body() != null ? ctx.body().buffer() : null;
        processRequest(ctx, body);
    }

    private void processRequest(RoutingContext ctx, Buffer body) {
        try {
            ODataRequest odRequest = buildODataRequest(ctx, body);
            ODataResponse odResponse = odataHandler.process(odRequest);

            if (odResponse == null) {
                LOG.error("OData handler returned a null response");
                sendError(ctx.response(), 500, CODE_SERVER_ERROR, MSG_SERVER_ERROR);
                return;
            }

            ODataResponse debugResponse = debug ? debugResponse(ctx, odRequest, odResponse) : null;
            if (debugResponse != null) {
                writeResponse(ctx.response(), debugResponse);
            } else if (odResponse.getStatusCode() == 500) {
                // Never send a core 500 body to the client: a deliberate ODataApplicationException
                // 500 may carry application text. The core has already logged the cause at ERROR,
                // so this line is DEBUG only.
                LOG.debug("OData processing ended with status 500; response body replaced");
                sendError(ctx.response(), 500, CODE_SERVER_ERROR, MSG_SERVER_ERROR);
            } else {
                writeResponse(ctx.response(), odResponse);
            }
        } catch (RejectedRequestException e) {
            sendError(ctx.response(), e.status, e.code, e.getMessage());
        } catch (Exception e) {
            LOG.error("Unexpected error while processing OData request", e);
            sendError(ctx.response(), 500, CODE_SERVER_ERROR, MSG_SERVER_ERROR);
        }
    }

    /** Wraps the response in the debug envelope when the client asked for one, otherwise returns null. */
    private ODataResponse debugResponse(RoutingContext ctx, ODataRequest odRequest, ODataResponse odResponse) {
        String format = ctx.request().getParam(DebugSupport.ODATA_DEBUG_QUERY_PARAMETER);
        if (!DebugSupport.ODATA_DEBUG_JSON.equals(format) && !DebugSupport.ODATA_DEBUG_HTML.equals(format)
                && !DebugSupport.ODATA_DEBUG_DOWNLOAD.equals(format)) {
            return null;
        }
        try {
            DebugSupport support = new DefaultDebugSupport();
            support.init(OData.newInstance());
            if (!support.isUserAuthorized()) {
                return null;
            }
            DebugInformation info = new DebugInformation();
            info.setRequest(odRequest);
            info.setApplicationResponse(odResponse);
            return support.createDebugResponse(format, info);
        } catch (RuntimeException e) {
            LOG.error("Could not assemble the debug response", e);
            return null;
        }
    }

    static void sendError(HttpServerResponse response, int status, String code, String message) {
        if (response.ended()) {
            return;
        }
        if (response.headWritten()) {
            // Too late to change status or headers; closing is the only honest signal.
            response.reset();
            return;
        }
        response.setStatusCode(status)
                .putHeader("Content-Type", "application/json;charset=UTF-8")
                .end(errorBody(code, message));
    }

    static String errorBody(String code, String message) {
        return "{\"error\":{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}}";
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

    private ODataRequest buildODataRequest(RoutingContext ctx, Buffer body) {
        HttpServerRequest vertxRequest = ctx.request();
        ODataRequest odRequest = new ODataRequest();

        // Set HTTP method
        HttpMethod httpMethod = extractMethod(vertxRequest);
        odRequest.setMethod(httpMethod);

        if (httpMethod == HttpMethod.DELETE && hasDeclaredBody(vertxRequest)) {
            throw new RejectedRequestException(400, CODE_BAD_REQUEST, MSG_DELETE_BODY);
        }

        // Set protocol
        odRequest.setProtocol(vertxRequest.version().name());

        // Copy headers
        copyHeaders(odRequest, vertxRequest);

        // Set body
        if (body != null && body.length() > 0) {
            odRequest.setBody(new ByteArrayInputStream(body.getBytes()));
        }

        // Fill URI information
        fillUriInformation(odRequest, ctx);

        return odRequest;
    }

    private HttpMethod extractMethod(HttpServerRequest request) {
        HttpMethod httpMethod;
        try {
            httpMethod = HttpMethod.valueOf(request.method().name());
        } catch (IllegalArgumentException e) {
            throw new RejectedRequestException(405, CODE_METHOD_NOT_ALLOWED, "HTTP method not allowed");
        }

        // Handle method tunneling for POST requests
        if (httpMethod != HttpMethod.POST) {
            return httpMethod;
        }

        String xHttpMethod = request.getHeader(HttpHeader.X_HTTP_METHOD);
        String xHttpMethodOverride = request.getHeader(HttpHeader.X_HTTP_METHOD_OVERRIDE);

        if (xHttpMethod == null && xHttpMethodOverride == null) {
            return httpMethod;
        }
        if (xHttpMethod != null && xHttpMethodOverride != null
                && !xHttpMethod.equalsIgnoreCase(xHttpMethodOverride)) {
            throw new RejectedRequestException(400, CODE_BAD_REQUEST, "Ambiguous X-HTTP-Method headers");
        }
        String tunneled = xHttpMethod != null ? xHttpMethod : xHttpMethodOverride;
        try {
            return HttpMethod.valueOf(tunneled.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new RejectedRequestException(400, CODE_BAD_REQUEST, "Invalid X-HTTP-Method header");
        }
    }

    private void copyHeaders(ODataRequest odRequest, HttpServerRequest vertxRequest) {
        for (Map.Entry<String, String> header : vertxRequest.headers()) {
            odRequest.addHeader(header.getKey(), header.getValue());
        }
    }

    private void fillUriInformation(ODataRequest odRequest, RoutingContext ctx) {
        HttpServerRequest request = ctx.request();

        // Scheme and authority of this server as the client addressed it through a trusted proxy,
        // or the server's own socket address; never the raw Host header.
        String scheme = request.scheme() != null ? request.scheme() : (request.isSSL() ? "https" : "http");
        String host = authority(request);

        String path = request.path();
        String query = request.query();

        String rawRequestUri = scheme + "://" + host + path;
        if (query != null && !query.isEmpty()) {
            rawRequestUri += "?" + query;
        }

        // Calculate OData path (path after the base path)
        String rawODataPath = path;
        String prefix = rootPath + basePath;
        if (!prefix.isEmpty() && path.startsWith(prefix)) {
            rawODataPath = path.substring(prefix.length());
            if (!rawODataPath.startsWith("/") && !rawODataPath.isEmpty()) {
                rawODataPath = "/" + rawODataPath;
            }
        }

        // Handle service resolution (split)
        String rawServiceResolutionUri = null;
        if (split > 0) {
            rawServiceResolutionUri = rawODataPath;
            String tempPath = rawODataPath;
            for (int i = 0; i < split; i++) {
                int index = tempPath.indexOf('/', 1);
                if (index == -1) {
                    tempPath = "";
                    break;
                } else {
                    tempPath = tempPath.substring(index);
                }
            }
            int end = rawServiceResolutionUri.length() - tempPath.length();
            rawServiceResolutionUri = rawServiceResolutionUri.substring(0, end);
            rawODataPath = tempPath;
        }

        // Calculate base URI
        String rawBaseUri = scheme + "://" + host + prefix;
        if (rawServiceResolutionUri != null) {
            rawBaseUri += rawServiceResolutionUri;
        }

        odRequest.setRawRequestUri(rawRequestUri);
        odRequest.setRawBaseUri(rawBaseUri);
        odRequest.setRawODataPath(rawODataPath);
        odRequest.setRawQueryPath(query);
        odRequest.setRawServiceResolutionUri(rawServiceResolutionUri);
    }

    /**
     * The authority used in {@code @odata.context}, {@code nextLink} and similar absolute URLs.
     * <p>
     * With proxy-address-forwarding and forwarded-host enabled Quarkus has already replaced
     * {@code authority()} using the {@code X-Forwarded-*} headers, so it is used as is. Otherwise
     * {@code authority()} is whatever the client put in its {@code Host} header, which must not be
     * reflected, so the address of the socket the request arrived on is used instead.
     */
    private String authority(HttpServerRequest request) {
        if (trustForwardedAuthority) {
            HostAndPort authority = request.authority();
            if (authority != null && authority.host() != null) {
                return format(authority.host(), authority.port());
            }
        }
        SocketAddress local = request.localAddress();
        if (local != null && local.host() != null) {
            return format(local.host(), local.port());
        }
        return "localhost";
    }

    private static String format(String host, int port) {
        String h = host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host;
        return port > 0 ? h + ":" + port : h;
    }

    private static boolean hasDeclaredBody(HttpServerRequest request) {
        if (request.getHeader("Transfer-Encoding") != null) {
            return true;
        }
        String length = request.getHeader("Content-Length");
        if (length == null) {
            return false;
        }
        try {
            return Long.parseLong(length.trim()) > 0;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private void writeResponse(HttpServerResponse response, ODataResponse odResponse) {
        try {
            // Set status code
            response.setStatusCode(odResponse.getStatusCode());

            // Copy headers
            Map<String, List<String>> headers = odResponse.getAllHeaders();
            if (headers != null) {
                for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                    String name = entry.getKey();
                    for (String value : entry.getValue()) {
                        if (HttpHeader.CONTENT_TYPE.equalsIgnoreCase(name)) {
                            response.putHeader(name, value);
                        } else {
                            response.headers().add(name, value);
                        }
                    }
                }
            }

            // Write body
            InputStream content = odResponse.getContent();
            ODataContent odataContent = odResponse.getODataContent();

            if (content != null) {
                VertxODataResponseWriter.writeInputStream(response, content);
            } else if (odataContent != null) {
                VertxODataResponseWriter.writeODataContent(response, odataContent);
            } else {
                response.end();
            }
        } catch (Exception e) {
            // Ensure response is always ended
            LOG.error("Error writing OData response", e);
            sendError(response, 500, CODE_SERVER_ERROR, MSG_SERVER_ERROR);
        }
    }

    private String normalizePath(String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) {
            return "";
        }
        // Ensure path starts with / and doesn't end with /
        String normalized = path;
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
