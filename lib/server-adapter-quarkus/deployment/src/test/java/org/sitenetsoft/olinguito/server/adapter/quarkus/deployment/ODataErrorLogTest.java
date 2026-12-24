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

import java.util.List;
import java.util.logging.LogRecord;

import io.quarkus.test.QuarkusUnitTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * A masked 500 leaves its cause, with stack trace, in the server log.
 */
class ODataErrorLogTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar
                    .addClasses(TestEdmProvider.class, TestEntityProcessor.class)
                    .addAsResource("application.properties"))
            .setLogRecordPredicate(r -> r.getThrown() != null
                    && r.getLevel().intValue() >= java.util.logging.Level.SEVERE.intValue())
            .assertLogRecords(ODataErrorLogTest::assertOneErrorWithCause);

    @Test
    void maskedServerErrorIsLoggedWithItsCause() {
        given()
                .when().get("/odata/Products(99)")
                .then()
                .statusCode(500)
                .body("error.message", equalTo("Internal server error"))
                .body(not(containsString("secret")));
    }

    static void assertOneErrorWithCause(List<LogRecord> records) {
        assertEquals(1, records.size(), "exactly one ERROR record with a throwable: " + records);
        Throwable thrown = records.get(0).getThrown();
        assertInstanceOf(IllegalStateException.class, thrown);
        assertEquals("secret", thrown.getMessage());
    }
}
