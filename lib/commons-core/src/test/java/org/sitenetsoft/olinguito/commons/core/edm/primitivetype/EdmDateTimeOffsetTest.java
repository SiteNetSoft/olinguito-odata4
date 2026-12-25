/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Copyright 2026 SiteNetSoft - Reduced test method visibility
 */
package org.sitenetsoft.olinguito.commons.core.edm.primitivetype;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Date;

import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeKind;
import org.junit.jupiter.api.Test;

class EdmDateTimeOffsetTest extends PrimitiveTypeBaseTest {

  final EdmPrimitiveType instance = EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.DateTimeOffset);

  @Test
  void toUriLiteral() throws Exception {
    assertEquals("2009-12-26T21:23:38Z", instance.toUriLiteral("2009-12-26T21:23:38Z"));
    assertEquals("2002-10-10T12:00:00-05:00", instance.toUriLiteral("2002-10-10T12:00:00-05:00"));
  }

  @Test
  void fromUriLiteral() throws Exception {
    assertEquals("2009-12-26T21:23:38Z", instance.fromUriLiteral("2009-12-26T21:23:38Z"));
    assertEquals("2002-10-10T12:00:00-05:00", instance.fromUriLiteral("2002-10-10T12:00:00-05:00"));
  }

  @Test
  void valueToStringFromInstant() throws Exception {
    Instant instant = Instant.parse("2012-02-29T01:02:03Z");
    assertEquals("2012-02-29T01:02:03Z", instance.valueToString(instant, null, null, null, null, null));
    assertEquals("2012-02-29T01:02:03Z", instance.valueToString(instant, null, null, 0, null, null));
    assertEquals("2012-02-29T01:02:03Z", instance.valueToString(instant, null, null, 5, null, null));
  }

  @Test
  void valueToStringFromZonedDateTime() throws Exception {
    ZonedDateTime zdt = ZonedDateTime.parse("2012-02-28T23:32:03-01:30");

    assertEquals("2012-02-28T23:32:03-01:30", instance.valueToString(zdt, null, null, null, null, null));

    zdt = zdt.withZoneSameInstant(ZoneId.of("GMT+11:00"));
    assertEquals("2012-02-29T12:02:03+11:00", instance.valueToString(zdt, null, null, null, null, null));

    zdt = zdt.plus(123, ChronoUnit.MILLIS);

    assertEquals("2012-02-29T12:02:03.123+11:00", instance.valueToString(zdt, null, null, null, null, null));
    assertEquals("2012-02-29T12:02:03.123+11:00", instance.valueToString(zdt, null, null, 3, null, null));

    zdt = zdt.plus(456789, ChronoUnit.NANOS);
    assertEquals("2012-02-29T12:02:03.123456789+11:00", instance.valueToString(zdt, null, null, 9, null, null));
  }

  @Test
  void valueToStringFromCalendar() throws Exception {
    Calendar dateTime = Calendar.getInstance();
    dateTime.clear();
    setTimeZone(dateTime, "GMT");
    dateTime.set(2012, 1, 29, 1, 2, 3);
    assertEquals("2012-02-29T01:02:03Z", instance.valueToString(dateTime, null, null, null, null, null));
    assertEquals("2012-02-29T01:02:03Z", instance.valueToString(dateTime, null, null, 0, null, null));
    assertEquals("2012-02-29T01:02:03Z", instance.valueToString(dateTime, null, null, 5, null, null));

    setTimeZone(dateTime, "GMT-1:30");
    assertEquals("2012-02-28T23:32:03-01:30", instance.valueToString(dateTime, null, null, null, null, null));

    setTimeZone(dateTime, "GMT+11:00");
    assertEquals("2012-02-29T12:02:03+11:00", instance.valueToString(dateTime, null, null, null, null, null));

    dateTime.set(Calendar.MILLISECOND, 503);
    assertEquals("2012-02-29T12:02:03.503+11:00", instance.valueToString(dateTime, null, null, null, null, null));
    assertEquals("2012-02-29T12:02:03.503+11:00", instance.valueToString(dateTime, null, null, 3, null, null));

    dateTime.set(Calendar.MILLISECOND, 530);
    assertEquals("2012-02-29T12:02:03.53+11:00", instance.valueToString(dateTime, null, null, null, null, null));
    assertEquals("2012-02-29T12:02:03.53+11:00", instance.valueToString(dateTime, null, null, 3, null, null));

    dateTime.set(Calendar.MILLISECOND, 53);
    assertEquals("2012-02-29T12:02:03.053+11:00", instance.valueToString(dateTime, null, null, null, null, null));
    assertEquals("2012-02-29T12:02:03.053+11:00", instance.valueToString(dateTime, null, null, 3, null, null));
  }

  @Test
  void valueToStringFromLong() throws Exception {
    Long millis = 1330558323000L;
    assertEquals("2012-02-29T23:32:03Z", instance.valueToString(millis, null, null, null, null, null));
    millis = 1330558323007L;
    assertEquals("2012-02-29T23:32:03.007Z", instance.valueToString(millis, null, null, null, null, null));
    assertEquals("2012-02-29T23:32:03.007Z", instance.valueToString(millis, null, null, 3, null, null));
    assertEquals("1969-12-31T23:59:59.9Z", instance.valueToString(-100L, null, null, 1, null, null));
    assertEquals("1969-12-31T23:59:59.98Z", instance.valueToString(-20L, null, null, 2, null, null));
  }

  @Test
  void valueToStringFromJavaUtilDate() throws Exception {
    final Long millis = 1330558323007L;
    final Date date = new Date(millis);
    assertEquals("2012-02-29T23:32:03.007Z", instance.valueToString(date, null, null, null, null, null));
    assertEquals("2012-02-29T23:32:03.007Z", instance.valueToString(date, null, null, 3, null, null));
  }

  @Test
  void valueToStringFromTimestamp() throws Exception {
    Timestamp timestamp = new Timestamp(0);
    timestamp.setNanos(120);
    assertEquals("1970-01-01T00:00:00.00000012Z", instance.valueToString(timestamp, null, null, null, null, null));
    assertEquals("1970-01-01T00:00:00.00000012Z", instance.valueToString(timestamp, null, null, 8, null, null));

  }

  @Test
  void valueToStringFromInvalidTypes() throws Exception {
    expectTypeErrorInValueToString(instance, Integer.valueOf(0));
    expectTypeErrorInValueToString(instance, Time.valueOf("12:13:14"));
    expectTypeErrorInValueToString(instance, java.sql.Date.valueOf("2019-10-25"));
  }

  @Test
  void valueOfStringToInstant() throws Exception {
    Instant instant = Instant.parse("2012-02-29T01:02:03Z");
    assertEquals(instant,
        instance.valueOfString("2012-02-29T01:02:03Z", null, null, null, null, null, Instant.class));
    assertEquals(instant,
        instance.valueOfString("2012-02-29T01:02:03", null, null, null, null, null, Instant.class));
  }

  @Test
  void valueOfStringToZonedDateTime() throws Exception {
    ZonedDateTime zdt = ZonedDateTime.parse("2012-02-29T01:02:03-01:30");
    assertEquals(zdt,
        instance.valueOfString("2012-02-29T01:02:03-01:30", null, null, null, null, null, ZonedDateTime.class));
  }

  @Test
  void valueOfStringToCalendar() throws Exception {
    Calendar dateTime = Calendar.getInstance();
    dateTime.clear();
    setTimeZone(dateTime, "GMT");
    dateTime.set(2012, 1, 29, 1, 2, 3);
    assertEqualCalendar(dateTime,
        instance.valueOfString("2012-02-29T01:02:03Z", null, null, null, null, null, Calendar.class));
    assertEqualCalendar(dateTime,
        instance.valueOfString("2012-02-29T01:02:03", null, null, null, null, null, Calendar.class));

    dateTime.clear();
    setTimeZone(dateTime, "GMT-01:30");
    dateTime.set(2012, 1, 29, 1, 2, 3);
    assertEquals(dateTime.getTime(),
        instance.valueOfString("2012-02-29T01:02:03-01:30", null, null, null, null, null, Date.class));

    dateTime.clear();
    setTimeZone(dateTime, "GMT+11:00");
    dateTime.set(2012, 1, 29, 1, 2, 3);
    assertEqualCalendar(dateTime,
        instance.valueOfString("2012-02-29T01:02:03+11:00", null, null, null, null, null, Calendar.class));
    dateTime.add(Calendar.MILLISECOND, 7);
    assertEqualCalendar(dateTime,
        instance.valueOfString("2012-02-29T01:02:03.007+11:00", null, null, 3, null, null, Calendar.class));
  }

  @Test
  void valueOfStringToTimestamp() throws Exception {
    assertEquals(530000001, instance
        .valueOfString("2012-02-29T01:02:03.530000001+11:00", null, null, 9, null, null, Timestamp.class)
        .getNanos());
  }

  @Test
  void valueOfStringToLong() throws Exception {
    Calendar dateTime = Calendar.getInstance();
    dateTime.clear();
    setTimeZone(dateTime, "GMT");
    dateTime.set(2012, 1, 29, 1, 2, 3);
    assertEquals(Long.valueOf(dateTime.getTimeInMillis()),
        instance.valueOfString("2012-02-29T01:02:03+00:00", null, null, null, null, null, Long.class));
    assertEquals(Long.valueOf(120000L),
        instance.valueOfString("1970-01-01T00:02Z", null, null, null, null, null, Long.class));
    assertEquals(Long.valueOf(120000L),
        instance.valueOfString("1970-01-01T00:02", null, null, null, null, null, Long.class));
    assertEquals(Long.valueOf(12L),
        instance.valueOfString("1970-01-01T00:00:00.012", null, null, 3, null, null, Long.class));
    assertEquals(Long.valueOf(120L),
        instance.valueOfString("1970-01-01T00:00:00.12", null, null, 2, null, null, Long.class));
  }

  @Test
  void valueOfStringToJavaSqlTime() throws Exception {
    assertEquals(new Time(120000L),
        instance.valueOfString("1970-01-01T00:02", null, null, null, null, null, Time.class));
    // java.sql.Time does not keep track of milliseconds.
    assertEquals(new Time(0),
        instance.valueOfString("1970-01-01T00:00:00.012", null, null, 3, null, null, Time.class));
    assertEquals(new Time(0),
        instance.valueOfString("1970-01-01T00:00:00.12", null, null, 2, null, null, Time.class));
  }

  @Test
  void valueOfStringToJavaSqlDate() throws Exception {
    assertEquals(new java.sql.Date(120000L),
        instance.valueOfString("1970-01-01T00:02", null, null, null, null, null, java.sql.Date.class));
    // java.sql.Time does not keep track of milliseconds.
    assertEquals(new java.sql.Date(0),
        instance.valueOfString("1970-01-01T00:00:00.012", null, null, 3, null, null, java.sql.Date.class));
    assertEquals(new java.sql.Date(0),
        instance.valueOfString("1970-01-01T00:00:00.12", null, null, 2, null, null, java.sql.Date.class));
  }

  @Test
  void valueOfStringInvalidData() throws Exception {
    expectContentErrorInValueOfString(instance, "2012-02-29T23:32:02X");
    expectContentErrorInValueOfString(instance, "2012-02-29T23:32:02+24:00");
    expectContentErrorInValueOfString(instance, "2012-02-30T01:02:03");
    expectContentErrorInValueOfString(instance, "2012-02-29T23:32:02.0000000000000");

    expectTypeErrorInValueOfString(instance, "2012-02-29T01:02:03Z");
  }


  /** A year that parses but does not fit the requested Java type is an invalid literal, not a RuntimeException. */
  @Test
  void outOfRangeYearIsAnInvalidLiteral() throws Exception {
    // epoch milliseconds overflow a long for this year on every JDK (Instant.toEpochMilli)
    org.junit.jupiter.api.Assertions.assertThrows(
        org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeException.class,
        () -> instance.valueOfString("+999999999-12-31T00:00:00Z", null, null, null, null, null, Long.class));
    // the default type (Timestamp) either holds the value or rejects it as a literal, never a RuntimeException
    try {
      instance.valueOfString("+999999999-12-31T00:00:00Z", null, null, null, null, null,
          instance.getDefaultType());
    } catch (final org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeException e) {
      // expected on JDKs whose Timestamp.from checks the range
    }
  }
}
