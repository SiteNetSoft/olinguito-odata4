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

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.core.http.DefaultHttpClientFactory;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * A misconfigured client fails the application at start, before any client bean is used:
 * basic-auth is configured while a user-supplied {@code HttpClientFactory} bean builds the
 * HTTP client, so the credentials could not be applied.
 */
class ODataClientStartupValidationTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar.addClasses(UserHttpClientFactory.class))
            .overrideConfigKey("quarkus.odata-client.basic-auth.enabled", "true")
            .overrideConfigKey("quarkus.odata-client.basic-auth.username", "user")
            .overrideConfigKey("quarkus.odata-client.basic-auth.password", "secret")
            .assertException(ODataClientStartupValidationTest::isBasicAuthConflict);

    @Test
    void applicationDoesNotStart() {
        fail("the application must not start");
    }

    private static void isBasicAuthConflict(Throwable thrown) {
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            if (t instanceof IllegalStateException && t.getMessage() != null
                    && t.getMessage().contains("quarkus.odata-client.basic-auth.enabled")
                    && t.getMessage().contains("HttpClientFactory bean")) {
                return;
            }
        }
        throw new AssertionError("expected the basic-auth / HttpClientFactory conflict at start", thrown);
    }

    /**
     * A user-supplied factory; with basic-auth configured it makes the client invalid.
     */
    @ApplicationScoped
    public static class UserHttpClientFactory extends DefaultHttpClientFactory {
    }
}
