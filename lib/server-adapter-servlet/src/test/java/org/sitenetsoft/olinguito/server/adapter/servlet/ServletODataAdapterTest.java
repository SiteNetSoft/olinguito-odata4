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
package org.sitenetsoft.olinguito.server.adapter.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.event.Level;

import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ODataRequestHandler;
import org.sitenetsoft.olinguito.server.api.ODataResponse;

class ServletODataAdapterTest {

    private ODataRequestHandler core;
    private ServletODataAdapter adapter;
    private HttpServletRequest req;
    private HttpServletResponse resp;
    private StringWriter body;

    @BeforeEach
    void setUp() throws IOException {
        core = mock(ODataRequestHandler.class);
        adapter = new ServletODataAdapter(core);
        req = mock(HttpServletRequest.class);
        resp = mock(HttpServletResponse.class);
        body = new StringWriter();
        when(resp.getWriter()).thenReturn(new PrintWriter(body));
        when(req.getInputStream()).thenReturn(emptyInput());
        when(req.getProtocol()).thenReturn("HTTP/1.1");
        when(req.getRequestURL()).thenReturn(new StringBuffer("http://localhost/odata/Products"));
        when(req.getRequestURI()).thenReturn("/odata/Products");
        when(req.getContextPath()).thenReturn("");
        when(req.getServletPath()).thenReturn("/odata");
        when(req.getHeaderNames()).thenReturn(Collections.emptyEnumeration());
    }

    private static ServletInputStream emptyInput() {
        final ByteArrayInputStream in = new ByteArrayInputStream(new byte[0]);
        return new ServletInputStream() {
            @Override public boolean isFinished() {
                return in.available() == 0;
            }
            @Override public boolean isReady() {
                return true;
            }
            @Override public void setReadListener(ReadListener l) { }
            @Override public int read() {
                return in.read();
            }
        };
    }

    private String bodyText() {
        return body.toString();
    }

    private static String message(String json) {
        Matcher m = Pattern.compile("\"message\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        assertTrue(m.find(), "no message in body: " + json);
        return m.group(1);
    }

    @Test
    void unknownMethodIsRejectedWithoutEchoingIt() {
        when(req.getMethod()).thenReturn("BREW<script>");

        adapter.process(req, resp);

        verify(resp).setStatus(405);
        assertEquals("Unsupported HTTP method", message(bodyText()));
        assertFalse(bodyText().contains("BREW"));
        assertFalse(bodyText().contains("<"));
    }

    @Test
    void xHttpMethodOverrideIsCaseInsensitive() {
        when(req.getMethod()).thenReturn("POST");
        when(req.getHeader("X-HTTP-Method")).thenReturn("patch");
        when(core.process(any(ODataRequest.class))).thenReturn(new ODataResponse());

        adapter.process(req, resp);

        ArgumentCaptor<ODataRequest> captor = ArgumentCaptor.forClass(ODataRequest.class);
        verify(core).process(captor.capture());
        assertEquals(HttpMethod.PATCH, captor.getValue().getMethod());
    }

    @Test
    void xHttpMethodOverrideOnGetIsRejected() {
        when(req.getMethod()).thenReturn("GET");
        when(req.getHeader("X-HTTP-Method")).thenReturn("DELETE");

        adapter.process(req, resp);

        verify(resp).setStatus(400);
        assertEquals("X-HTTP-Method is only allowed with POST", message(bodyText()));
        assertFalse(bodyText().contains("DELETE"));
    }

    @Test
    void conflictingOverrideHeadersAreRejectedWithoutEchoingThem() {
        when(req.getMethod()).thenReturn("POST");
        when(req.getHeader("X-HTTP-Method")).thenReturn("PATCH");
        when(req.getHeader("X-HTTP-Method-Override")).thenReturn("DELETE");

        adapter.process(req, resp);

        verify(resp).setStatus(400);
        assertEquals("Conflicting X-HTTP-Method headers", message(bodyText()));
        assertFalse(bodyText().contains("PATCH"));
        assertFalse(bodyText().contains("DELETE"));
    }

    @Test
    void invalidOverrideValueIsRejectedWithoutEchoingIt() {
        when(req.getMethod()).thenReturn("POST");
        when(req.getHeader("X-HTTP-Method")).thenReturn("EVIL<x>");

        adapter.process(req, resp);

        verify(resp).setStatus(400);
        assertEquals("Invalid X-HTTP-Method value", message(bodyText()));
        assertFalse(bodyText().contains("EVIL"));
    }

    @Test
    void runtimeExceptionBecomesODataServerError() {
        when(req.getMethod()).thenReturn("GET");
        when(core.process(any(ODataRequest.class))).thenThrow(new IllegalStateException("secret"));

        RecordingLogProvider.EVENTS.clear();
        adapter.process(req, resp);

        verify(resp).setStatus(500);
        assertTrue(bodyText().contains("\"code\":\"ServerError\""), bodyText());
        assertEquals("Internal server error", message(bodyText()));
        assertFalse(bodyText().contains("secret"));
        assertOneErrorWithStackTrace(IllegalStateException.class, "secret");
    }

    @Test
    void ioExceptionIsStillLoggedAndMapped() throws IOException {
        when(req.getMethod()).thenReturn("GET");
        when(req.getInputStream()).thenThrow(new IOException("disk detail"));

        RecordingLogProvider.EVENTS.clear();
        adapter.process(req, resp);

        verify(resp).setStatus(500);
        assertEquals("Internal server error", message(bodyText()));
        assertFalse(bodyText().contains("disk detail"));
        assertOneErrorWithStackTrace(IOException.class, "disk detail");
    }

    @Test
    void splitCannotChangeAfterFirstRequest() {
        when(req.getMethod()).thenReturn("GET");
        when(core.process(any(ODataRequest.class))).thenReturn(new ODataResponse());

        adapter.setSplit(1);
        adapter.process(req, resp);

        assertThrows(IllegalStateException.class, () -> adapter.setSplit(2));
    }

    /** Exactly one ERROR event, carrying the original exception (hence its stack trace). */
    private static void assertOneErrorWithStackTrace(Class<?> type, String exceptionMessage) {
        List<RecordingLogProvider.Event> errors = RecordingLogProvider.EVENTS.stream()
                .filter(e -> e.level() == Level.ERROR).toList();
        assertEquals(1, errors.size(), "expected one ERROR log line: " + errors);
        Throwable t = errors.get(0).throwable();
        assertTrue(type.isInstance(t), "logged throwable: " + t);
        assertEquals(exceptionMessage, t.getMessage());
        assertTrue(t.getStackTrace().length > 0);
    }
}
