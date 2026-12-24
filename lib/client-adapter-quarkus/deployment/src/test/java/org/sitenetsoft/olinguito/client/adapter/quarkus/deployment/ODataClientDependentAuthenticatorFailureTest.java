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
package org.sitenetsoft.olinguito.client.adapter.quarkus.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.Dependent;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientAuthenticator;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * When the start-up validation fails (a bearer authenticator and basic-auth on one client), the
 * {@code @Dependent} authenticator instance it created is destroyed all the same. The events go to a
 * file because the failed application's class loader, and its static state, is gone when the check runs.
 */
class ODataClientDependentAuthenticatorFailureTest {

    private static final String CREATED = "created";
    private static final String DESTROYED = "destroyed";

    /** One file per test JVM, shared by both class loaders of this class. */
    private static final Path EVENTS = Path.of(System.getProperty("java.io.tmpdir"),
            "olinguito-dependent-authenticator-" + ProcessHandle.current().pid() + ".events");

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar.addClasses(DependentAuthenticator.class))
            .overrideConfigKey("quarkus.odata-client.basic-auth.enabled", "true")
            .overrideConfigKey("quarkus.odata-client.basic-auth.username", "user")
            .overrideConfigKey("quarkus.odata-client.basic-auth.password", "secret")
            .assertException(ODataClientDependentAuthenticatorFailureTest::validationFailedAndCleanedUp);

    @Test
    void applicationDoesNotStart() {
        fail("the application must not start");
    }

    private static void validationFailedAndCleanedUp(Throwable thrown) {
        boolean conflict = false;
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            conflict |= t instanceof IllegalStateException && t.getMessage() != null
                    && t.getMessage().contains("ODataClientAuthenticator");
        }
        if (!conflict) {
            throw new AssertionError("expected the bearer / basic-auth conflict at start", thrown);
        }
        List<String> events;
        try {
            events = Files.readAllLines(EVENTS);
            Files.delete(EVENTS);
        } catch (IOException e) {
            throw new AssertionError("no authenticator events were recorded", e);
        }
        long created = events.stream().filter(CREATED::equals).count();
        long destroyed = events.stream().filter(DESTROYED::equals).count();
        if (created < 1 || destroyed != created) {
            throw new AssertionError("created " + created + ", destroyed " + destroyed, thrown);
        }
    }

    private static synchronized void increment(String event) {
        try {
            Files.writeString(EVENTS, event + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * A {@code @Dependent} authenticator counting, JVM-wide, its instances and their destruction.
     */
    @Dependent
    public static class DependentAuthenticator implements ODataClientAuthenticator {

        public DependentAuthenticator() {
            increment(CREATED);
        }

        @PreDestroy
        void destroyed() {
            increment(DESTROYED);
        }

        @Override
        public Optional<String> bearerToken(String clientName) {
            return Optional.of("tok");
        }
    }
}
