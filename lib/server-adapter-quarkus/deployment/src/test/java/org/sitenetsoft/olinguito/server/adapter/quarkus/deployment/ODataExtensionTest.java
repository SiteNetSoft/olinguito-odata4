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
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

/**
 * Integration tests for the OData Quarkus extension.
 * <p>
 * The application runs on a random test port ({@code quarkus.http.test-port=0}); forwarded-header
 * handling and the debug flag need different configuration and are covered in
 * {@link ODataForwardedHostTest} and {@link ODataDebugFlagTest}.
 */
class ODataExtensionTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar
                    .addClasses(TestEdmProvider.class, TestEntityProcessor.class)
                    .addAsResource("application.properties"));

    @Test
    void testServiceDocumentEndpoint() {
        given()
                .when().get("/odata")
                .then()
                .statusCode(200)
                .body(containsString("@odata.context"));
    }

    @Test
    void testMetadataEndpoint() {
        given()
                .when().get("/odata/$metadata")
                .then()
                .statusCode(200)
                .contentType(containsString("xml"));
    }

    @Test
    void testEntitySetEndpoint() {
        given()
                .when().get("/odata/Products")
                .then()
                .statusCode(200)
                .body(containsString("value"));
    }

    @Test
    void testNonODataEndpointReturns404() {
        given()
                .when().get("/nonexistent")
                .then()
                .statusCode(404);
    }

    @Test
    void rawHostIsNotReflectedWhenForwardingOff() {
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

    @Test
    void serverErrorBodyHasNoMessage() {
        given()
                .when().get("/odata/Products(99)")
                .then()
                .statusCode(500)
                .contentType(containsString("json"))
                .body("error.code", equalTo("ServerError"))
                .body("error.message", equalTo("Internal server error"))
                .body(not(containsString("secret")))
                .body(not(containsString("IllegalStateException")));
    }

    @Test
    void deleteWithBodyIsReadOrRefused() {
        given()
                .contentType("application/json")
                .body("{\"x\":1}")
                .when().delete("/odata/Products(1)")
                .then()
                .statusCode(400)
                .body("error.code", equalTo("BadRequest"))
                .body("error.message", equalTo("DELETE must not carry a body"));
    }

    @Test
    void deleteWithoutBodyStillWorks() {
        given()
                .when().delete("/odata/Products(1)")
                .then()
                .statusCode(204);
    }

    @Test
    void debugEnvelopeIsNotProducedWhenFlagIsOff() {
        given()
                .when().get("/odata/Products?odata-debug=json")
                .then()
                .statusCode(200)
                .body("$", not(hasKey("request")))
                .body(containsString("@odata.context"));
    }

    @Test
    void postBodyIsReadAndProcessed() {
        given()
                .contentType("application/json")
                .body("{\"ID\":4,\"Name\":\"Product 4\"}")
                .when().post("/odata/Products")
                .then()
                .statusCode(201);
    }

    @Test
    void tunnelledPatchViaPostIsProcessed() {
        given()
                .contentType("application/json")
                .header("X-HTTP-Method", "PATCH")
                .body("{\"Name\":\"Renamed\"}")
                .when().post("/odata/Products(1)")
                .then()
                .statusCode(204);
    }

    @Test
    void unknownTunnelledMethodDoesNotEchoHeaderValue() {
        given()
                .contentType("application/json")
                .header("X-HTTP-Method", "ZZ-attacker-value")
                .body("{}")
                .when().post("/odata/Products")
                .then()
                .statusCode(400)
                .body(not(containsString("attacker")));
    }
}
