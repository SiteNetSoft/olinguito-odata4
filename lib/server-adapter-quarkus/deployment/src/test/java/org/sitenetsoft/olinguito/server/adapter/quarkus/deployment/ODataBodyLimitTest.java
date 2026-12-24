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

import java.io.ByteArrayInputStream;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static io.restassured.RestAssured.given;

/**
 * The OData routes honour {@code quarkus.http.limits.max-body-size}, also for chunked requests.
 */
class ODataBodyLimitTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar
                    .addClasses(TestEdmProvider.class, TestEntityProcessor.class)
                    .addAsResource("application.properties"))
            .overrideConfigKey("quarkus.http.limits.max-body-size", "1K");

    @Test
    void chunkedBodyOverTheLimitIsRejected() {
        byte[] big = new byte[16 * 1024];
        java.util.Arrays.fill(big, (byte) 'a');
        given()
                .contentType("application/json")
                .body(new ByteArrayInputStream(big))
                .when().post("/odata/Products")
                .then()
                .statusCode(413);
    }

    @Test
    void bodyWithinTheLimitIsAccepted() {
        given()
                .contentType("application/json")
                .body("{\"ID\":4}")
                .when().post("/odata/Products")
                .then()
                .statusCode(201);
    }
}
