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
 */
package org.sitenetsoft.olinguito.server.adapter.quarkus.runtime;

import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.http.HttpVersion;
import io.vertx.core.net.HostAndPort;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.RoutingContext;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ODataRequestHandler;
import org.sitenetsoft.olinguito.server.api.ODataResponse;

import io.vertx.core.MultiMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link VertxODataHandler}: base URI computation and error bodies.
 */
class VertxODataHandlerTest {

    private final ODataRequestHandler core = mock(ODataRequestHandler.class);

    private RoutingContext context(String hostHeader, HostAndPort authority, String scheme) {
        HttpServerRequest request = mock(HttpServerRequest.class);
        HttpServerResponse response = mock(HttpServerResponse.class);
        RoutingContext ctx = mock(RoutingContext.class);
        when(ctx.request()).thenReturn(request);
        when(ctx.response()).thenReturn(response);
        when(response.setStatusCode(anyInt())).thenReturn(response);
        when(response.putHeader(anyString(), anyString())).thenReturn(response);
        when(request.method()).thenReturn(io.vertx.core.http.HttpMethod.GET);
        when(request.version()).thenReturn(HttpVersion.HTTP_1_1);
        when(request.headers()).thenReturn(MultiMap.caseInsensitiveMultiMap().add("Host", hostHeader));
        when(request.getHeader("Host")).thenReturn(hostHeader);
        when(request.authority()).thenReturn(authority);
        when(request.scheme()).thenReturn(scheme);
        when(request.localAddress()).thenReturn(SocketAddress.inetSocketAddress(8080, "10.0.0.5"));
        when(request.path()).thenReturn("/api/odata/Products");
        when(request.query()).thenReturn(null);
        return ctx;
    }

    private ODataRequest capture(VertxODataHandler handler, RoutingContext ctx) {
        ODataResponse ok = new ODataResponse();
        ok.setStatusCode(204);
        when(core.process(any())).thenReturn(ok);
        handler.handle(ctx);
        ArgumentCaptor<ODataRequest> captor = ArgumentCaptor.forClass(ODataRequest.class);
        verify(core).process(captor.capture());
        return captor.getValue();
    }

    @Test
    void forwardingOffUsesServerSocketNotHostHeader() {
        RoutingContext ctx = context("evil.example.test", HostAndPort.create("evil.example.test", -1), "http");
        ODataRequest odRequest = capture(new VertxODataHandler(core, "/odata", 0, "/api", false, false), ctx);

        assertEquals("http://10.0.0.5:8080/api/odata", odRequest.getRawBaseUri());
        assertFalse(odRequest.getRawRequestUri().contains("evil.example.test"));
        assertEquals("/Products", odRequest.getRawODataPath());
    }

    @Test
    void forwardingOnUsesRewrittenSchemeAndAuthority() {
        RoutingContext ctx = context("internal:8080", HostAndPort.create("api.example.test", -1), "https");
        ODataRequest odRequest = capture(new VertxODataHandler(core, "/odata", 0, "/api", true, false), ctx);

        assertEquals("https://api.example.test/api/odata", odRequest.getRawBaseUri());
        assertEquals("https://api.example.test/api/odata/Products", odRequest.getRawRequestUri());
    }

    @Test
    void unexpectedExceptionGivesFixedBodyWithoutMessage() {
        RoutingContext ctx = context("h", HostAndPort.create("h", -1), "http");
        when(core.process(any())).thenThrow(new IllegalStateException("secret"));
        new VertxODataHandler(core, "/odata", 0).handle(ctx);

        HttpServerResponse response = ctx.response();
        verify(response).setStatusCode(500);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(response).end(body.capture());
        assertTrue(body.getValue().contains("\"code\":\"ServerError\""));
        assertTrue(body.getValue().contains("Internal server error"));
        assertFalse(body.getValue().contains("secret"));
    }

    @Test
    void coreFiveHundredBodyIsReplaced() {
        RoutingContext ctx = context("h", HostAndPort.create("h", -1), "http");
        ODataResponse leaking = new ODataResponse();
        leaking.setStatusCode(500);
        leaking.setContent(new java.io.ByteArrayInputStream("secret".getBytes()));
        when(core.process(any())).thenReturn(leaking);
        new VertxODataHandler(core, "/odata", 0).handle(ctx);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(ctx.response()).end(body.capture());
        assertFalse(body.getValue().contains("secret"));
    }

    @Test
    void unknownTunnelledMethodDoesNotEchoHeaderValue() {
        RoutingContext ctx = context("h", HostAndPort.create("h", -1), "http");
        HttpServerRequest request = ctx.request();
        when(request.method()).thenReturn(io.vertx.core.http.HttpMethod.POST);
        when(request.getHeader("X-HTTP-Method")).thenReturn("ZZ-attacker-value");
        when(request.bodyHandler(any())).thenAnswer(inv -> {
            io.vertx.core.Handler<io.vertx.core.buffer.Buffer> h = inv.getArgument(0);
            h.handle(io.vertx.core.buffer.Buffer.buffer());
            return request;
        });
        new VertxODataHandler(core, "/odata", 0).handle(ctx);

        verify(ctx.response()).setStatusCode(400);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(ctx.response()).end(body.capture());
        assertFalse(body.getValue().contains("attacker"));
    }
}
