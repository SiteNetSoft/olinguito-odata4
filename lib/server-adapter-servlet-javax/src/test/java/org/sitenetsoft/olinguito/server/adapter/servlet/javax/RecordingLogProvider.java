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
package org.sitenetsoft.olinguito.server.adapter.servlet.javax;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.ILoggerFactory;
import org.slf4j.IMarkerFactory;
import org.slf4j.Logger;
import org.slf4j.Marker;
import org.slf4j.event.Level;
import org.slf4j.helpers.BasicMarkerFactory;
import org.slf4j.helpers.LegacyAbstractLogger;
import org.slf4j.helpers.MessageFormatter;
import org.slf4j.helpers.NOPMDCAdapter;
import org.slf4j.spi.MDCAdapter;
import org.slf4j.spi.SLF4JServiceProvider;

/**
 * Test-only SLF4J provider that records log events in memory, so tests can assert on
 * logging without adding a logging dependency.
 */
public final class RecordingLogProvider implements SLF4JServiceProvider {

    /** One recorded log call. */
    public record Event(Level level, String message, Throwable throwable) { }

    static final List<Event> EVENTS = new CopyOnWriteArrayList<>();

    private final ILoggerFactory loggerFactory = RecordingLogProvider::newLogger;
    private final IMarkerFactory markerFactory = new BasicMarkerFactory();
    private final MDCAdapter mdcAdapter = new NOPMDCAdapter();

    private static Logger newLogger(String name) {
        return new LegacyAbstractLogger() {
            private static final long serialVersionUID = 1L;

            {
                this.name = name;
            }

            @Override protected String getFullyQualifiedCallerName() {
                return null;
            }

            @Override
            protected void handleNormalizedLoggingCall(Level level, Marker marker, String msg,
                                                       Object[] args, Throwable t) {
                EVENTS.add(new Event(level, MessageFormatter.basicArrayFormat(msg, args), t));
            }

            @Override public boolean isTraceEnabled() {
                return true;
            }
            @Override public boolean isDebugEnabled() {
                return true;
            }
            @Override public boolean isInfoEnabled() {
                return true;
            }
            @Override public boolean isWarnEnabled() {
                return true;
            }
            @Override public boolean isErrorEnabled() {
                return true;
            }
        };
    }

    @Override public ILoggerFactory getLoggerFactory() {
        return loggerFactory;
    }
    @Override public IMarkerFactory getMarkerFactory() {
        return markerFactory;
    }
    @Override public MDCAdapter getMDCAdapter() {
        return mdcAdapter;
    }
    @Override public String getRequestedApiVersion() {
        return "2.0.99";
    }
    @Override public void initialize() { }
}
