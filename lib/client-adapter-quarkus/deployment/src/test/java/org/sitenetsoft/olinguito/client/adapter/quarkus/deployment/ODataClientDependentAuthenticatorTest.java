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

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientAuthenticator;
import org.sitenetsoft.olinguito.client.api.ODataClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The start-up validation of the clients looks up the {@link ODataClientAuthenticator} bean; a
 * {@code @Dependent} instance created only for that check is destroyed again, before any request.
 */
class ODataClientDependentAuthenticatorTest {

    static final AtomicInteger CREATED = new AtomicInteger();
    static final AtomicInteger DESTROYED = new AtomicInteger();

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar.addClasses(DependentAuthenticator.class));

    @Inject
    ODataClient client;

    @Test
    void validationInstancesAreDestroyed() {
        // Nothing has used the (lazy) client yet: every instance so far came from the validation
        assertTrue(CREATED.get() > 0, "the validation looked the authenticator up");
        assertEquals(CREATED.get(), DESTROYED.get(), "every @Dependent instance made for validation is destroyed");
    }

    /**
     * A {@code @Dependent} authenticator counting its instances and their destruction.
     */
    @Dependent
    public static class DependentAuthenticator implements ODataClientAuthenticator {

        public DependentAuthenticator() {
            CREATED.incrementAndGet();
        }

        @PreDestroy
        void destroyed() {
            DESTROYED.incrementAndGet();
        }

        @Override
        public Optional<String> bearerToken(String clientName) {
            return Optional.of("tok");
        }
    }
}
