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

import java.net.URI;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * A proxy over a user-supplied factory that is not an Apache factory fails at start, and the
 * message names the user's bean class, not the generated client proxy.
 */
class ODataClientProxyOverUserFactoryTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar.addClasses(NonApacheFactory.class))
            .overrideConfigKey("quarkus.odata-client.proxy.enabled", "true")
            .overrideConfigKey("quarkus.odata-client.proxy.uri", "http://127.0.0.1:3128")
            .assertException(ODataClientProxyOverUserFactoryTest::namesTheBeanClass);

    @Test
    void applicationDoesNotStart() {
        fail("the application must not start");
    }

    private static void namesTheBeanClass(Throwable thrown) {
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            if (t instanceof IllegalStateException && t.getMessage() != null
                    && t.getMessage().contains("proxy.enabled")) {
                if (t.getMessage().endsWith(NonApacheFactory.class.getName())
                        && !t.getMessage().contains("_ClientProxy")) {
                    return;
                }
                throw new AssertionError("the message must name the bean class: " + t.getMessage(), thrown);
            }
        }
        throw new AssertionError("expected the proxy / HttpClientFactory conflict at start", thrown);
    }

    /**
     * A user-supplied factory that is not an Apache factory; the proxy cannot be applied to it.
     */
    @ApplicationScoped
    public static class NonApacheFactory implements HttpClientFactory {

        @Override
        public ODataHttpClient create(HttpMethod method, URI uri) {
            throw new UnsupportedOperationException("not used");
        }

        @Override
        public void close(ODataHttpClient httpClient) {
            // nothing to release
        }
    }
}
