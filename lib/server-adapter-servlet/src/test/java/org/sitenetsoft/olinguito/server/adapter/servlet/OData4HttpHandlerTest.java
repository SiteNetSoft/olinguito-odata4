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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.Test;

import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEdmProvider;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.core.ErrorHandler;
import org.sitenetsoft.olinguito.server.core.MetadataParser;
import org.sitenetsoft.olinguito.server.core.legacy.ProcessorServiceHandler;
import org.sitenetsoft.olinguito.server.core.requests.DataRequest;
import org.sitenetsoft.olinguito.server.core.responses.ServiceResponse;

/**
 * The core-ext dispatch path: an unexpected exception thrown by a {@code ServiceHandler} escapes
 * {@code ServiceDispatcher} and reaches {@link OData4HttpHandler}'s {@code ErrorHandler}.
 */
class OData4HttpHandlerTest {

  @Test
  void unexpectedServiceHandlerFailureIsA500WithoutEchoAndIsLoggedOnce() throws Exception {
    final MetadataParser parser = new MetadataParser();
    final InputStream in = getClass().getClassLoader().getResourceAsStream("trippin.xml");
    assertNotNull(in, "trippin.xml not found on test classpath");
    final CsdlEdmProvider provider =
        parser.buildEdmProvider(new InputStreamReader(in, StandardCharsets.UTF_8));
    final OData odata = OData.newInstance();
    final ServiceMetadata metadata = odata.createServiceMetadata(provider, Collections.emptyList());

    final IllegalStateException failure = new IllegalStateException("secret");
    final OData4HttpHandler handler = new OData4HttpHandler(odata, metadata);
    handler.register(new ProcessorServiceHandler() {
      @Override
      public <T extends ServiceResponse> void read(final DataRequest request, final T response) {
        throw failure;
      }
    });

    final HttpServletRequest req = mock(HttpServletRequest.class);
    final HttpServletResponse resp = mock(HttpServletResponse.class);
    when(req.getMethod()).thenReturn("GET");
    when(req.getInputStream()).thenReturn(emptyInput());
    when(req.getProtocol()).thenReturn("HTTP/1.1");
    when(req.getRequestURL()).thenReturn(new StringBuffer("http://localhost/odata/People"));
    when(req.getRequestURI()).thenReturn("/odata/People");
    when(req.getContextPath()).thenReturn("");
    when(req.getServletPath()).thenReturn("/odata");
    when(req.getHeaderNames()).thenReturn(Collections.emptyEnumeration());
    final ByteArrayOutputStream body = new ByteArrayOutputStream();
    when(resp.getOutputStream()).thenReturn(capture(body));

    final Logger logger = Logger.getLogger(ErrorHandler.class.getName());
    final List<LogRecord> records = new CopyOnWriteArrayList<>();
    final Handler logCapture = new Handler() {
      @Override
      public void publish(final LogRecord logRecord) {
        records.add(logRecord);
      }

      @Override
      public void flush() {
        // nothing buffered
      }

      @Override
      public void close() {
        // nothing to release
      }
    };
    logger.addHandler(logCapture);
    try {
      handler.process(req, resp);
    } finally {
      logger.removeHandler(logCapture);
    }

    verify(resp).setStatus(500);
    final String text = body.toString(StandardCharsets.UTF_8);
    assertTrue(text.contains("\"message\""), text);
    assertFalse(text.contains("secret"), text);
    final List<LogRecord> errors = records.stream().filter(r -> r.getLevel() == Level.SEVERE).toList();
    assertEquals(1, errors.size(), "expected exactly one ERROR record: " + errors);
    assertSame(failure, errors.get(0).getThrown());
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
      @Override public void setReadListener(final ReadListener l) { }
      @Override public int read() {
        return in.read();
      }
    };
  }

  private static ServletOutputStream capture(final ByteArrayOutputStream out) {
    return new ServletOutputStream() {
      @Override public boolean isReady() {
        return true;
      }
      @Override public void setWriteListener(final WriteListener l) { }
      @Override public void write(final int b) {
        out.write(b);
      }
      @Override public void write(final byte[] b, final int off, final int len) {
        out.write(b, off, len);
      }
    };
  }
}
