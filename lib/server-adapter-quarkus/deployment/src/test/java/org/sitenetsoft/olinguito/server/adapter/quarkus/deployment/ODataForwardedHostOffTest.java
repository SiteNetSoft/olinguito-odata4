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
package org.sitenetsoft.olinguito.server.adapter.quarkus.deployment;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

/**
 * Address forwarding on but forwarded-host off: Quarkus leaves {@code authority()} as the client's raw
 * {@code Host}, so the adapter must not use it.
 */
class ODataForwardedHostOffTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar
                    .addClasses(TestEdmProvider.class, TestEntityProcessor.class)
                    .addAsResource("application.properties"))
            .overrideConfigKey("quarkus.http.proxy.proxy-address-forwarding", "true");

    @Test
    void spoofedHostIsNotReflected() {
        given()
                .header("Host", "evil.example.test")
                .header("X-Forwarded-Host", "evil2.example.test")
                .when().get("/odata/Products")
                .then()
                .statusCode(200)
                .body(containsString("@odata.context"))
                .body(not(containsString("evil.example.test")))
                .body(not(containsString("evil2.example.test")));
    }
}
