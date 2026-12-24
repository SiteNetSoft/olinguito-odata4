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
 * Copyright 2026 SiteNetSoft - Replaced Arrays.asList with List.of/Set.of
 * Copyright 2026 SiteNetSoft - Reduced test method visibility
 * Copyright 2026 SiteNetSoft - OLINGO-1550: Test for $apply=groupby absent key properties
 * Copyright 2026 SiteNetSoft - OLINGO-1307: Test $expand on complex nav props without $select
 * Copyright 2026 SiteNetSoft - Tests for the omit-values preference (OData 4.01, Protocol Section 8.2.8.6)
 * Copyright 2026 SiteNetSoft - omit-values: non-nullable-missing exception, streamed collection,
 * and entry-point-reset regression tests
 * Copyright 2026 SiteNetSoft - Tests for GeoJSON collection-valued properties and the geo round trip
 * Copyright 2026 SiteNetSoft - Tests for entity-typed and entity-collection values in JSON payloads
 * Copyright 2026 SiteNetSoft - OLINGO-1505: Tests for stream-property media links at metadata=minimal
 * Copyright 2026 SiteNetSoft - Pin instance annotations and omit-values=nulls on stream properties
 * Copyright 2026 SiteNetSoft - Re-point the omit-values stream pin at full metadata (fix round 1)
 * Copyright 2026 SiteNetSoft - Review 2026-12-16: a wrong stored value is not echoed in the message
 */
package org.sitenetsoft.olinguito.server.core.serializer.json;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.sitenetsoft.olinguito.commons.api.constants.Constantsv01;
import org.sitenetsoft.olinguito.commons.api.data.Annotation;
import org.sitenetsoft.olinguito.commons.api.data.ComplexValue;
import org.sitenetsoft.olinguito.commons.api.Constants;
import org.sitenetsoft.olinguito.commons.api.data.ContextURL;
import org.sitenetsoft.olinguito.commons.api.data.ContextURL.Suffix;
import org.sitenetsoft.olinguito.commons.api.data.Entity;
import org.sitenetsoft.olinguito.commons.api.data.EntityCollection;
import org.sitenetsoft.olinguito.commons.api.data.EntityIterator;
import org.sitenetsoft.olinguito.commons.api.data.Link;
import org.sitenetsoft.olinguito.commons.api.data.Operation;
import org.sitenetsoft.olinguito.commons.api.data.Property;
import org.sitenetsoft.olinguito.commons.api.data.ValueType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmComplexType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntityContainer;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntitySet;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntityType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeKind;
import org.sitenetsoft.olinguito.commons.core.edm.primitivetype.EdmPrimitiveTypeFactory;
import org.sitenetsoft.olinguito.commons.api.edm.EdmNavigationProperty;
import org.sitenetsoft.olinguito.commons.api.edm.EdmProperty;
import org.sitenetsoft.olinguito.commons.api.edm.EdmStructuredType;
import org.sitenetsoft.olinguito.commons.api.edm.FullQualifiedName;
import org.sitenetsoft.olinguito.commons.api.edm.constants.EdmTypeKind;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Geospatial.Dimension;
import org.sitenetsoft.olinguito.commons.api.edm.geo.GeospatialCollection;
import org.sitenetsoft.olinguito.commons.api.edm.geo.LineString;
import org.sitenetsoft.olinguito.commons.api.edm.geo.MultiLineString;
import org.sitenetsoft.olinguito.commons.api.edm.geo.MultiPoint;
import org.sitenetsoft.olinguito.commons.api.edm.geo.MultiPolygon;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Point;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Polygon;
import org.sitenetsoft.olinguito.commons.api.edm.geo.SRID;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ODataContent;
import org.sitenetsoft.olinguito.server.api.ODataContentWriteErrorCallback;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.api.serializer.ComplexSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EntityCollectionSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EntitySerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.ODataSerializer;
import org.sitenetsoft.olinguito.server.api.serializer.PrimitiveSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.ReferenceCollectionSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.ReferenceSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerException;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerResult;
import org.sitenetsoft.olinguito.server.api.uri.UriHelper;
import org.sitenetsoft.olinguito.server.api.uri.UriInfoResource;
import org.sitenetsoft.olinguito.server.api.uri.UriResourceComplexProperty;
import org.sitenetsoft.olinguito.server.api.uri.UriResourceNavigation;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.CountOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandItem;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.LevelsExpandOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.SelectItem;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.SelectOption;
import org.sitenetsoft.olinguito.server.core.serializer.ExpandSelectMock;
import org.sitenetsoft.olinguito.server.tecsvc.MetadataETagSupport;
import org.sitenetsoft.olinguito.server.tecsvc.data.DataProvider;
import org.sitenetsoft.olinguito.server.tecsvc.provider.EdmTechProvider;
import org.hamcrest.CoreMatchers;
import org.hamcrest.Matcher;
import org.hamcrest.MatcherAssert;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ODataJsonSerializerTest {
  private static final OData odata = OData.newInstance();
  private static final ServiceMetadata metadata = odata.createServiceMetadata(
      new EdmTechProvider(), Collections.emptyList(), new MetadataETagSupport("W/\"metadataETag\""));
  private static final EdmEntityContainer entityContainer = metadata.getEdm().getEntityContainer();
  private final DataProvider data = new DataProvider(odata, metadata.getEdm());
  private final ODataSerializer serializer = new ODataJsonSerializer(ContentType.JSON);
  private final ODataSerializer serializerNoMetadata = new ODataJsonSerializer(ContentType.JSON_NO_METADATA);
  private final ODataSerializer serializerFullMetadata = new ODataJsonSerializer(ContentType.JSON_FULL_METADATA);
  private final ODataSerializer serializerIEEECompatible =
      new ODataJsonSerializer(ContentType.create(ContentType.JSON, ContentType.PARAMETER_IEEE754_COMPATIBLE, "true"));
  private final UriHelper helper = odata.createUriHelper();
  private final ODataSerializer serializerV401 = new ODataJsonSerializer(ContentType.JSON, new Constantsv01());
  private final ODataSerializer serializerNoMetadataV401 = 
      new ODataJsonSerializer(ContentType.JSON_NO_METADATA, new Constantsv01());
  private final ODataSerializer serializerFullMetadataV401 = 
      new ODataJsonSerializer(ContentType.JSON_FULL_METADATA, new Constantsv01());
  

  @Test
  void entitySimple() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyString\":\"First Resource - positive values\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,"
        + "\"PropertySByte\":127,"
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDecimal\":34,"
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate\":\"2012-12-03\","
        + "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyTimeOfDay\":\"03:26:05\""
        + "}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void entitySimpleNewDateTimeAPI() throws Exception {
	  final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
	  final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
	  entity.getProperty("PropertyDate").setValue(ValueType.PRIMITIVE, LocalDate.parse("2012-12-03"));
	  entity.getProperty("PropertyDateTimeOffset")
	  .setValue(ValueType.PRIMITIVE, Instant.parse("2012-12-03T07:16:23Z"));
	  entity.getProperty("PropertyTimeOfDay").setValue(ValueType.PRIMITIVE, LocalTime.parse("03:26:05"));
	  InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
			  EntitySerializerOptions.with()
			  .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
			  .build()).getContent();
	  final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
	  final String expectedResult = "{"
			  + "\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
			  + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
			  + "\"PropertyInt16\":32767,"
			  + "\"PropertyString\":\"First Resource - positive values\","
			  + "\"PropertyBoolean\":true,"
			  + "\"PropertyByte\":255,"
			  + "\"PropertySByte\":127,"
			  + "\"PropertyInt32\":2147483647,"
			  + "\"PropertyInt64\":9223372036854775807,"
			  + "\"PropertySingle\":1.79E20,"
			  + "\"PropertyDouble\":-1.79E19,"
			  + "\"PropertyDecimal\":34,"
			  + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
			  + "\"PropertyDate\":\"2012-12-03\","
			  + "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
			  + "\"PropertyDuration\":\"PT6S\","
			  + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
			  + "\"PropertyTimeOfDay\":\"03:26:05\""
			  + "}";
	  Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void entitySimpleMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializerFullMetadata.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#olingo.odata.test1.ETAllPrim\","
        + "\"@odata.id\":\"ESAllPrim(32767)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyString\":\"First Resource - positive values\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte@odata.type\":\"#Byte\","
        + "\"PropertyByte\":255,"
        + "\"PropertySByte@odata.type\":\"#SByte\","
        + "\"PropertySByte\":127,"
        + "\"PropertyInt32@odata.type\":\"#Int32\","
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64@odata.type\":\"#Int64\","
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySingle@odata.type\":\"#Single\","
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDecimal@odata.type\":\"#Decimal\","
        + "\"PropertyDecimal\":34,"
        + "\"PropertyBinary@odata.type\":\"#Binary\","
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate@odata.type\":\"#Date\","
        + "\"PropertyDate\":\"2012-12-03\","
        + "\"PropertyDateTimeOffset@odata.type\":\"#DateTimeOffset\","
        + "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
        + "\"PropertyDuration@odata.type\":\"#Duration\","
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid@odata.type\":\"#Guid\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyTimeOfDay@odata.type\":\"#TimeOfDay\","
        + "\"PropertyTimeOfDay\":\"03:26:05\","
        + "\"NavPropertyETTwoPrimOne@odata.navigationLink\":\"ESTwoPrim(32767)\","
        + "\"NavPropertyETTwoPrimMany@odata.navigationLink\":\"ESAllPrim(32767)/NavPropertyETTwoPrimMany\","
        + "\"#olingo.odata.test1.BAETAllPrimRT\":{"
        +   "\"title\":\"olingo.odata.test1.BAETAllPrimRT\","
        +   "\"target\":\"ESAllPrim(32767)/olingo.odata.test1.BAETAllPrimRT\""
        + "}}";        

    Assertions.assertEquals(expected, resultString);
  }
  
  @Test
  void entitySetMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entityCol = data.readAll(edmEntitySet);
    InputStream result = serializerFullMetadata.entityCollection(metadata, edmEntitySet.getEntityType(), entityCol,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{" + 
        "\"@odata.context\":\"$metadata#ESAllPrim\"," + 
        "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\"," + 
        "\"#olingo.odata.test1.BAESAllPrimRTETAllPrim\":{" + 
          "\"title\":\"olingo.odata.test1.BAESAllPrimRTETAllPrim\"," + 
          "\"target\":\"ESAllPrim/olingo.odata.test1.BAESAllPrimRTETAllPrim\"" + 
        "}," + 
        "\"#olingo.odata.test1.BAESAllPrimRT\":{" + 
          "\"title\":\"olingo.odata.test1.BAESAllPrimRT\"," + 
          "\"target\":\"ESAllPrim/olingo.odata.test1.BAESAllPrimRT\"" + 
        "}," + 
        "\"#olingo.odata.test1.BFNESAllPrimRTCTAllPrim\":{" + 
          "\"title\":\"olingo.odata.test1.BFNESAllPrimRTCTAllPrim\"," + 
          "\"target\":\"ESAllPrim/olingo.odata.test1.BFNESAllPrimRTCTAllPrim\"" + 
        "}," + 
        "\"value\":[" + 
          "{" + 
            "\"@odata.type\":\"#olingo.odata.test1.ETAllPrim\"," + 
            "\"@odata.id\":\"ESAllPrim(32767)\"," + 
            "\"PropertyInt16@odata.type\":\"#Int16\"," + 
            "\"PropertyInt16\":32767," + 
            "\"PropertyString\":\"First Resource - positive values\"," + 
            "\"PropertyBoolean\":true," + 
            "\"PropertyByte@odata.type\":\"#Byte\"," + 
            "\"PropertyByte\":255," + 
            "\"PropertySByte@odata.type\":\"#SByte\"," + 
            "\"PropertySByte\":127," + 
            "\"PropertyInt32@odata.type\":\"#Int32\"," + 
            "\"PropertyInt32\":2147483647," + 
            "\"PropertyInt64@odata.type\":\"#Int64\"," + 
            "\"PropertyInt64\":9223372036854775807," + 
            "\"PropertySingle@odata.type\":\"#Single\"," + 
            "\"PropertySingle\":1.79E20," + 
            "\"PropertyDouble\":-1.79E19," + 
            "\"PropertyDecimal@odata.type\":\"#Decimal\"," + 
            "\"PropertyDecimal\":34," + 
            "\"PropertyBinary@odata.type\":\"#Binary\"," + 
            "\"PropertyBinary\":\"ASNFZ4mrze8=\"," + 
            "\"PropertyDate@odata.type\":\"#Date\"," + 
            "\"PropertyDate\":\"2012-12-03\"," + 
            "\"PropertyDateTimeOffset@odata.type\":\"#DateTimeOffset\"," + 
            "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\"," + 
            "\"PropertyDuration@odata.type\":\"#Duration\"," + 
            "\"PropertyDuration\":\"PT6S\"," + 
            "\"PropertyGuid@odata.type\":\"#Guid\"," + 
            "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\"," + 
            "\"PropertyTimeOfDay@odata.type\":\"#TimeOfDay\"," + 
            "\"PropertyTimeOfDay\":\"03:26:05\"," + 
            "\"NavPropertyETTwoPrimOne@odata.navigationLink\":\"ESTwoPrim(32767)\"," + 
            "\"NavPropertyETTwoPrimMany@odata.navigationLink\":\"ESAllPrim(32767)/NavPropertyETTwoPrimMany\"," + 
        "\"#olingo.odata.test1.BAETAllPrimRT\":{" + 
          "\"title\":\"olingo.odata.test1.BAETAllPrimRT\"," + 
          "\"target\":\"ESAllPrim(32767)/olingo.odata.test1.BAETAllPrimRT\"" + 
        "}},";

    Assertions.assertTrue(resultString.startsWith(expected));
  }  
  
  @Test
  void entitySetMetadataFullWithExpand() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entityCol = data.readAll(edmEntitySet);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETTwoPrimOne")));
    InputStream result = serializerFullMetadata.entityCollection(metadata, edmEntitySet.getEntityType(), entityCol,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{" + 
        "\"@odata.context\":\"$metadata#ESAllPrim\"," + 
        "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\"," + 
        "\"#olingo.odata.test1.BAESAllPrimRTETAllPrim\":{" + 
          "\"title\":\"olingo.odata.test1.BAESAllPrimRTETAllPrim\"," + 
          "\"target\":\"ESAllPrim/olingo.odata.test1.BAESAllPrimRTETAllPrim\"" + 
        "}," + 
        "\"#olingo.odata.test1.BAESAllPrimRT\":{" + 
          "\"title\":\"olingo.odata.test1.BAESAllPrimRT\"," + 
          "\"target\":\"ESAllPrim/olingo.odata.test1.BAESAllPrimRT\"" + 
        "}," + 
        "\"#olingo.odata.test1.BFNESAllPrimRTCTAllPrim\":{" + 
          "\"title\":\"olingo.odata.test1.BFNESAllPrimRTCTAllPrim\"," + 
          "\"target\":\"ESAllPrim/olingo.odata.test1.BFNESAllPrimRTCTAllPrim\"" + 
        "}," + 
        "\"value\":[" + 
          "{" + 
            "\"@odata.type\":\"#olingo.odata.test1.ETAllPrim\"," + 
            "\"@odata.id\":\"ESAllPrim(32767)\"," + 
            "\"PropertyInt16@odata.type\":\"#Int16\"," + 
            "\"PropertyInt16\":32767," + 
            "\"PropertyString\":\"First Resource - positive values\"," + 
            "\"PropertyBoolean\":true," + 
            "\"PropertyByte@odata.type\":\"#Byte\"," + 
            "\"PropertyByte\":255," + 
            "\"PropertySByte@odata.type\":\"#SByte\"," + 
            "\"PropertySByte\":127," + 
            "\"PropertyInt32@odata.type\":\"#Int32\"," + 
            "\"PropertyInt32\":2147483647," + 
            "\"PropertyInt64@odata.type\":\"#Int64\"," + 
            "\"PropertyInt64\":9223372036854775807," + 
            "\"PropertySingle@odata.type\":\"#Single\"," + 
            "\"PropertySingle\":1.79E20," + 
            "\"PropertyDouble\":-1.79E19," + 
            "\"PropertyDecimal@odata.type\":\"#Decimal\"," + 
            "\"PropertyDecimal\":34," + 
            "\"PropertyBinary@odata.type\":\"#Binary\"," + 
            "\"PropertyBinary\":\"ASNFZ4mrze8=\"," + 
            "\"PropertyDate@odata.type\":\"#Date\"," + 
            "\"PropertyDate\":\"2012-12-03\"," + 
            "\"PropertyDateTimeOffset@odata.type\":\"#DateTimeOffset\"," + 
            "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\"," + 
            "\"PropertyDuration@odata.type\":\"#Duration\"," + 
            "\"PropertyDuration\":\"PT6S\"," + 
            "\"PropertyGuid@odata.type\":\"#Guid\"," + 
            "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\"," + 
            "\"PropertyTimeOfDay@odata.type\":\"#TimeOfDay\"," + 
            "\"PropertyTimeOfDay\":\"03:26:05\"," + 
            "\"NavPropertyETTwoPrimOne@odata.navigationLink\":\"ESTwoPrim(32767)\"," + 
            "\"NavPropertyETTwoPrimMany@odata.navigationLink\":\"ESAllPrim(32767)/NavPropertyETTwoPrimMany\"," +
            "\"NavPropertyETTwoPrimOne\":{" + 
            "\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\"," + 
            "\"@odata.id\":\"ESTwoPrim(32767)\"," + 
            "\"PropertyInt16@odata.type\":\"#Int16\"," + 
            "\"PropertyInt16\":32767," + 
            "\"PropertyString\":\"Test String4\"," + 
            "\"NavPropertyETAllPrimOne@odata.navigationLink\":\"ESAllPrim(32767)\"," +
            "\"NavPropertyETAllPrimMany@odata.navigationLink\":\"ESTwoPrim(32767)/NavPropertyETAllPrimMany\"," +
            "\"#olingo.odata.test1.BAETTwoPrimRTString\":{" +
            "\"title\":\"olingo.odata.test1.BAETTwoPrimRTString\"," + 
            "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTString\"" + 
            "}," + 
            "\"#olingo.odata.test1.BAETTwoPrimRTCollString\":{" + 
            "\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollString\"," + 
            "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTCollString\"" + 
            "}," + 
            "\"#olingo.odata.test1.BAETTwoPrimRTCTAllPrim\":{" + 
            "\"title\":\"olingo.odata.test1.BAETTwoPrimRTCTAllPrim\"," + 
            "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTCTAllPrim\"" + 
            "}," + 
            "\"#olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\":{" + 
            "\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\"," + 
            "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\"" + 
            "}" + 
            "}," +
          "\"#olingo.odata.test1.BAETAllPrimRT\":{" + 
          "\"title\":\"olingo.odata.test1.BAETAllPrimRT\"," + 
          "\"target\":\"ESAllPrim(32767)/olingo.odata.test1.BAETAllPrimRT\"" + 
        "}},";

    Assertions.assertTrue(resultString.startsWith(expected));
  }  
  
  @Test
  void entityAllPrimAllNull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.getProperties().retainAll(Collections.singletonList(entity.getProperties().get(0)));
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(),
        entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyString\":null,\"PropertyBoolean\":null,"
        + "\"PropertyByte\":null,\"PropertySByte\":null,"
        + "\"PropertyInt32\":null,\"PropertyInt64\":null,"
        + "\"PropertySingle\":null,\"PropertyDouble\":null,\"PropertyDecimal\":null,"
        + "\"PropertyBinary\":null,"
        + "\"PropertyDate\":null,\"PropertyDateTimeOffset\":null,\"PropertyDuration\":null,"
        + "\"PropertyGuid\":null,\"PropertyTimeOfDay\":null}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityAllPrimAllNullOmitted() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.getProperties().retainAll(Collections.singletonList(entity.getProperties().get(0)));
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(),
        entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityAllPrimOmitNullsNoNullsUnaffected() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyString\":\"First Resource - positive values\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,"
        + "\"PropertySByte\":127,"
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDecimal\":34,"
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate\":\"2012-12-03\","
        + "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyTimeOfDay\":\"03:26:05\""
        + "}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityAllPrimOmitNullsKeepsInstanceAnnotatedNullProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final Property property = entity.getProperty("PropertyString");
    property.setValue(ValueType.PRIMITIVE, null);
    final Annotation annotation = new Annotation();
    annotation.setTerm("custom.term");
    annotation.setType("Boolean");
    annotation.setValue(ValueType.PRIMITIVE, true);
    property.getAnnotations().add(annotation);

    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"PropertyString@custom.term\":true"));
    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"PropertyString\":null"));
  }

  @Test
  void entityCompAllPrimOmitNullsAppliesToNestedComplexProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final ComplexValue complexValue = entity.getProperty("PropertyComp").asComplex();
    for (final Property nested : complexValue.getValue()) {
      if (nested.getName().equals("PropertyString")) {
        nested.setValue(ValueType.PRIMITIVE, null);
      }
    }
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESCompAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.etag\":\"W/\\\"32767\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyComp\":{"
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,"
        + "\"PropertyDate\":\"2012-10-03\","
        + "\"PropertyDateTimeOffset\":\"2012-10-03T07:16:23.1234567Z\","
        + "\"PropertyDecimal\":34.27,"
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySByte\":127,"
        + "\"PropertyTimeOfDay\":\"01:00:01\""
        + "}}";
    Assertions.assertEquals(expectedResult, resultString);
    MatcherAssert.assertThat(resultString, CoreMatchers.not(CoreMatchers.containsString("PropertyString")));
  }

  @Test
  void entityMixPrimCollCompOmitNullsKeepsEmptyCollectionNotOmitted() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.getProperty("CollPropertyString").setValue(ValueType.COLLECTION_PRIMITIVE, null);
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"CollPropertyString\":[]"));
  }

  @Test
  void entityCollectionOmitNulls() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    for (final Entity entity : entitySet.getEntities()) {
      entity.getProperties().retainAll(Collections.singletonList(entity.getProperties().get(0)));
    }
    final String resultString = new String(serializer.entityCollection(metadata, edmEntitySet.getEntityType(),
        entitySet,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .omitNulls(true)
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    MatcherAssert.assertThat(resultString, CoreMatchers.not(CoreMatchers.containsString("PropertyString")));
    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"PropertyInt16\":32767"));
  }

  @Test
  void entityCollectionOmitNullsFalseKeepsNulls() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    for (final Entity entity : entitySet.getEntities()) {
      entity.getProperties().retainAll(Collections.singletonList(entity.getProperties().get(0)));
    }
    final String resultString = new String(serializer.entityCollection(metadata, edmEntitySet.getEntityType(),
        entitySet,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"PropertyString\":null"));
  }

  @Test
  void entityAllPrimKeyNullOmitNullsStillThrows() throws Exception {
    // Behavior matrix: omit-values=nulls must not affect the existing non-nullable-missing-property
    // exception. ESAllPrim's key property (PropertyInt16) is non-nullable; a missing/absent key
    // property must still fail even with .omitNulls(true) set.
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.getProperties().clear();
    final SerializerException exception = assertThrows(SerializerException.class, () ->
        serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
                .omitNulls(true)
                .build()));
    MatcherAssert.assertThat(exception.getMessage(),
        CoreMatchers.containsString("Non-nullable property not present"));
  }

  @Test
  void entityCollectionStreamedOmitNulls() throws Exception {
    // Behavior matrix + threading coverage: entityCollectionIntoStream (the synchronous write body
    // behind entityCollectionStreamed()) must also honor omit-values=nulls.
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityIterator entityIterator = new EntityIterator() {
      final EntityCollection entityCollection = data.readAll(edmEntitySet);
      final Iterator<Entity> innerIterator = entityCollection.iterator();

      @Override
      public List<Operation> getOperations() {
        return entityCollection.getOperations();
      }

      @Override
      public boolean hasNext() {
        return innerIterator.hasNext();
      }
      @Override
      public Entity next() {
        final Entity entity = innerIterator.next();
        entity.getProperty("PropertyString").setValue(ValueType.PRIMITIVE, null);
        return entity;
      }
    };

    ODataContent result = serializer.entityCollectionStreamed(
        metadata, edmEntitySet.getEntityType(), entityIterator,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .omitNulls(true)
            .build()).getODataContent();
    ByteArrayOutputStream bout = new ByteArrayOutputStream();
    result.write(bout);
    final String resultString = new String(bout.toByteArray(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(resultString, CoreMatchers.not(CoreMatchers.containsString("PropertyString")));
    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"PropertyInt16\":32767"));
  }

  @Test
  void omitNullsDoesNotLeakFromEntityCallIntoLaterComplexCall() throws Exception {
    // Defensive-reset coverage: complex() shares the omitNulls field with entity()/entityCollection()
    // via the same writeProperty/writeComplexValue chain, but ComplexSerializerOptions has no
    // omit-values option. A stateful field must not leak omitNulls=true from a prior entity() call
    // (on the SAME serializer instance) into a later complex() call. Uses two different entity sets
    // so the second data.readAll() below is unaffected by DataProvider's shared in-memory object
    // identity (readAll() returns the same cached instances within a single test, not fresh copies).
    final EdmEntitySet allPrimEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity allPrimEntity = data.readAll(allPrimEntitySet).getEntities().get(0);
    allPrimEntity.getProperty("PropertyString").setValue(ValueType.PRIMITIVE, null);
    serializer.entity(metadata, allPrimEntitySet.getEntityType(), allPrimEntity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(allPrimEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build());

    // PropertyComp on ESCompAllPrim is a CTAllPrim, whose PropertyString is nullable (unlike
    // ESMixPrimCollComp's CTTwoPrim-typed PropertyComp, whose PropertyString is non-nullable).
    final EdmEntitySet compEntitySet = entityContainer.getEntitySet("ESCompAllPrim");
    final EdmProperty edmProperty = (EdmProperty) compEntitySet.getEntityType().getProperty("PropertyComp");
    final Property complexProperty = data.readAll(compEntitySet).getEntities().get(0).getProperty("PropertyComp");
    for (final Property nested : complexProperty.asComplex().getValue()) {
      if (nested.getName().equals("PropertyString")) {
        nested.setValue(ValueType.PRIMITIVE, null);
      }
    }
    final String resultString = new String(serializer.complex(metadata, (EdmComplexType) edmProperty.getType(),
        complexProperty,
        ComplexSerializerOptions.with()
            .contextURL(ContextURL.with()
                .entitySet(compEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName())
                .build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    MatcherAssert.assertThat(resultString, CoreMatchers.containsString("\"PropertyString\":null"));
  }

  @Test
  void entityAllPrimKeyNull() throws Exception {
      assertThrows(SerializerException.class, () -> {
          final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
          Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
          entity.getProperties().clear();
          serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
          EntitySerializerOptions.with()
          .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
          .build());
      });
  }

  @Test
  void entityWrongData() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.getProperties().get(0).setValue(ValueType.PRIMITIVE, false);
    try {
      serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
          EntitySerializerOptions.with()
              .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
              .build());
      Assertions.fail("Expected exception not thrown!");
    } catch (final SerializerException e) {
      Assertions.assertEquals(SerializerException.MessageKeys.WRONG_PROPERTY_VALUE, e.getMessageKey());
      final String message = e.getLocalizedMessage();
      MatcherAssert.assertThat(message, CoreMatchers.containsString("PropertyInt16"));
      // the stored value is not echoed to the client (review 2026-12-16, JSON serializer I7)
      MatcherAssert.assertThat(message, CoreMatchers.not(CoreMatchers.containsString("false")));
    }
  }

  @Test
  void entitySetCompAllPrim() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompAllPrim");
    EntityCollection entitySet = data.readAll(edmEntitySet);
    entitySet.setCount(entitySet.getEntities().size());
    entitySet.setNext(URI.create("/next"));
    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);
    InputStream result = serializer.entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .count(countOption)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(resultString, CoreMatchers.startsWith("{"
        + "\"@odata.context\":\"$metadata#ESCompAllPrim\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.count\":4,\"value\":["
        + "{\"@odata.etag\":\"W/\\\"32767\\\"\","));
    MatcherAssert.assertThat(resultString, CoreMatchers.endsWith("}}],"
        + "\"@odata.nextLink\":\"/next\"}"));

    int count = 0;
    int index = -1;
    while ((index = resultString.indexOf("PropertyInt16\":", ++index)) > 0) {
      count++;
    }
    Assertions.assertEquals(8, count);
  }

  @Test
  void entityCollectionStreamed() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityIterator entityIterator = new EntityIterator() {
      final EntityCollection entityCollection = data.readAll(edmEntitySet);
      final Iterator<Entity> innerIterator = entityCollection.iterator();
      
      @Override
      public List<Operation> getOperations() {
        return entityCollection.getOperations();
      } 
      
      @Override
      public boolean hasNext() {
        return innerIterator.hasNext();
      }
      @Override
      public Entity next() {
        return innerIterator.next();
      }
    };
    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);

    ODataContent result = serializer.entityCollectionStreamed(
        metadata, edmEntitySet.getEntityType(), entityIterator,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build()).getODataContent();
    ByteArrayOutputStream bout = new ByteArrayOutputStream();
    result.write(bout);
    final String resultString = new String(bout.toByteArray(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(resultString, CoreMatchers.startsWith("{"
        + "\"@odata.context\":\"$metadata#ESAllPrim\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"PropertyInt16\":32767,\"PropertyString\""));
    MatcherAssert.assertThat(resultString, CoreMatchers.endsWith(
        "\"PropertyTimeOfDay\":\"00:01:01\"}]}"));

    int count = 0;
    int index = -1;
    while ((index = resultString.indexOf("PropertyInt16\":", ++index)) > 0) {
      count++;
    }
    Assertions.assertEquals(4, count);
  }

  @Test
  void entityCollectionStreamedWithError() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityIterator entityIterator = new EntityIterator() {
      final EntityCollection entityCollection = data.readAll(edmEntitySet);
      final Iterator<Entity> innerIterator = entityCollection.iterator();
      
      @Override
      public List<Operation> getOperations() {
        return entityCollection.getOperations();
      } 
      
      @Override
      public boolean hasNext() {
        return innerIterator.hasNext();
      }
      @Override
      public Entity next() {
        Entity e =  new Entity();
        e.setId(URI.create("id"));
        return e;
      }
    };
    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);

    ODataContentWriteErrorCallback errorCallback = (context, channel) -> {
      try {
        Exception ex = context.getException();
        Assertions.assertEquals(ex, context.getODataLibraryException());
        String msgKey = context.getODataLibraryException().getMessageKey().getKey();
        String toChannel = "ERROR: " + msgKey;
        channel.write(ByteBuffer.wrap(toChannel.getBytes(StandardCharsets.UTF_8)));
      } catch (IOException e) {
        throw new RuntimeException("Error in error.");
      }
    };

    ODataContent result = serializer.entityCollectionStreamed(
        metadata, edmEntitySet.getEntityType(), entityIterator,
        EntityCollectionSerializerOptions.with()
            .writeContentErrorCallback(errorCallback)
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build()).getODataContent();
    ByteArrayOutputStream bout = new ByteArrayOutputStream();
    result.write(bout);
    final String resultString = new String(bout.toByteArray(), StandardCharsets.UTF_8);
    Assertions.assertEquals("ERROR: MISSING_PROPERTY", resultString);
  }


  @Test
  void entityCollAllPrim() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().serviceRoot(URI.create("http://host/service/"))
                .entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"http://host/service/$metadata#ESCollAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":1,"
        + "\"CollPropertyString\":"
        + "[\"Employee1@company.example\",\"Employee2@company.example\",\"Employee3@company.example\"],"
        + "\"CollPropertyBoolean\":[true,false,true],"
        + "\"CollPropertyByte\":[50,200,249],"
        + "\"CollPropertySByte\":[-120,120,126],"
        + "\"CollPropertyInt16\":[1000,2000,30112],"
        + "\"CollPropertyInt32\":[23232323,11223355,10000001],"
        + "\"CollPropertyInt64\":[929292929292,333333333333,444444444444],"
        + "\"CollPropertySingle\":[1790.0,26600.0,3210.0],"
        + "\"CollPropertyDouble\":[-17900.0,-2.78E7,3210.0],"
        + "\"CollPropertyDecimal\":[12,-2,1234],"
        + "\"CollPropertyBinary\":[\"q83v\",\"ASNF\",\"VGeJ\"],"
        + "\"CollPropertyDate\":[\"1958-12-03\",\"1999-08-05\",\"2013-06-25\"],"
        + "\"CollPropertyDateTimeOffset\":[\"2015-08-12T03:08:34Z\",\"1970-03-28T12:11:10Z\","
        + "\"1948-02-17T09:09:09Z\"],"
        + "\"CollPropertyDuration\":[\"PT13S\",\"PT5H28M0S\",\"PT1H0S\"],"
        + "\"CollPropertyGuid\":[\"ffffff67-89ab-cdef-0123-456789aaaaaa\",\"eeeeee67-89ab-cdef-0123-456789bbbbbb\","
        + "\"cccccc67-89ab-cdef-0123-456789cccccc\"],"
        + "\"CollPropertyTimeOfDay\":[\"04:14:13\",\"23:59:59\",\"01:12:33\"]"
        + "}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityCompAllPrim() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESCompAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.etag\":\"W/\\\"32767\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyComp\":{"
        + "\"PropertyString\":\"First Resource - first\","
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,"
        + "\"PropertyDate\":\"2012-10-03\","
        + "\"PropertyDateTimeOffset\":\"2012-10-03T07:16:23.1234567Z\","
        + "\"PropertyDecimal\":34.27,"
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySByte\":127,"
        + "\"PropertyTimeOfDay\":\"01:00:01\""
        + "}}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityMixPrimCollComp() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESMixPrimCollComp/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"CollPropertyString\":"
        + "[\"Employee1@company.example\",\"Employee2@company.example\",\"Employee3@company.example\"],"
        + "\"PropertyComp\":{\"PropertyInt16\":111,\"PropertyString\":\"TEST A\"},"
        + "\"CollPropertyComp\":["
        + "{\"PropertyInt16\":123,\"PropertyString\":\"TEST 1\"},"
        + "{\"PropertyInt16\":456,\"PropertyString\":\"TEST 2\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTBase\",\"PropertyInt16\":789,"
        + "\"PropertyString\":\"TEST 3\",\"AdditionalPropString\":\"ADD TEST\"}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void derivedEntityESCompCollDerived() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompCollDerived");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult =  "{"
        + "\"@odata.context\":\"$metadata#ESCompCollDerived/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":12345,"
        + "\"PropertyCompAno\":{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTBaseAno\","
        + "\"PropertyString\":\"Num111\","
        + "\"AdditionalPropString\":\"Test123\""
        + "},"
        + "\"CollPropertyCompAno\":["
        + "{\"@odata.type\":\"#olingo.odata.test1.CTBaseAno\","
        + "\"PropertyString\":\"TEST12345\","
        + "\"AdditionalPropString\":\"Additional12345\"},"
        + "{\"PropertyString\":\"TESTabcd\"}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void deriveEntityESAllPrimDerivedOne() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrimDerived");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
   
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETTwoPrimOne")));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult =   "{\"@odata.context\":\"$metadata#ESAllPrimDerived/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,\"PropertyString\":\"First Resource - positive values\",\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,\"PropertySByte\":127,\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySingle\":1.79E20,\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDecimal\":34,\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate\":\"2012-12-03\",\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\",\"PropertyTimeOfDay\":\"03:26:05\","
        + "\"NavPropertyETTwoPrimOne\":{\"@odata.type\":\"#olingo.odata.test1.ETBase\",\"PropertyInt16\":32766,"
        + "\"PropertyString\":\"Test String1\",\"AdditionalPropertyString_5\":\"Additional String1\"}}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  

  @Test
  void deriveEntityWithNull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrimDerived");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
   
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETTwoPrimOne")));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult =   "{\"@odata.context\":\"$metadata#ESAllPrimDerived/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\",\"PropertyInt16\":-32768,"
        + "\"PropertyString\":\"Second Resource - negative values\","
        + "\"PropertyBoolean\":false,\"PropertyByte\":0,\"PropertySByte\":-128,"
        + "\"PropertyInt32\":-2147483648,\"PropertyInt64\":-9223372036854775808,"
        + "\"PropertySingle\":-1.79E8,\"PropertyDouble\":-179000.0,\"PropertyDecimal\":-34,"
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\",\"PropertyDate\":\"2015-11-05\","
        + "\"PropertyDateTimeOffset\":\"2005-12-03T07:17:08Z\",\"PropertyDuration\":\"PT9S\","
        + "\"PropertyGuid\":\"76543201-23ab-cdef-0123-456789dddfff\","
        + "\"PropertyTimeOfDay\":\"23:49:14\",\"NavPropertyETTwoPrimOne\":null}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void deriveEntityESAllPrimDerived() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrimDerived");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(2);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETTwoPrimMany")));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    
    final String expectedResult =    "{\"@odata.context\":\"$metadata#ESAllPrimDerived/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\",\"PropertyInt16\":0,\"PropertyString\":\"\","
        + "\"PropertyBoolean\":false,\"PropertyByte\":0,\"PropertySByte\":0,\"PropertyInt32\":0,\"PropertyInt64\":0,"
        + "\"PropertySingle\":0.0,\"PropertyDouble\":0.0,\"PropertyDecimal\":0,\"PropertyBinary\":\"\","
        + "\"PropertyDate\":\"1970-01-01\","
        + "\"PropertyDateTimeOffset\":\"2005-12-03T00:00:00Z\",\"PropertyDuration\":\"PT0S\","
        + "\"PropertyGuid\":\"76543201-23ab-cdef-0123-456789cccddd\","
        + "\"PropertyTimeOfDay\":\"00:01:01\","
        + "\"NavPropertyETTwoPrimMany\":["
        + "{\"PropertyInt16\":-365,\"PropertyString\":\"Test String2\"},"
        + "{\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.ETBase\","
        + "\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\","
        + "\"AdditionalPropertyString_5\":\"Additional String1\"}]}";
    Assertions.assertEquals(expectedResult, resultString);
  
  }

  @Test
  void entityMixPrimCollCompAllNull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.getProperties().retainAll(Collections.singletonList(entity.getProperties().get(0)));
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESMixPrimCollComp/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"CollPropertyString\":[],\"PropertyComp\":null,\"CollPropertyComp\":[]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void nullCollectionButInDataMap() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixEnumDefCollComp");
    Entity entity = new Entity();
    entity.setId(URI.create("id"));
    entity.addProperty(new Property(null, "PropertyEnumString", ValueType.ENUM, 6));
    entity.addProperty(new Property(null, "CollPropertyEnumString", ValueType.COLLECTION_ENUM, null));
    entity.addProperty(new Property(null, "PropertyDefString", ValueType.PRIMITIVE, "Test"));
    entity.addProperty(new Property(null, "CollPropertyDefString", ValueType.COLLECTION_PRIMITIVE, null));
    ComplexValue complexValue = new ComplexValue();
    complexValue.getValue().add(entity.getProperty("PropertyEnumString"));
    complexValue.getValue().add(entity.getProperty("CollPropertyEnumString"));
    complexValue.getValue().add(entity.getProperty("PropertyDefString"));
    complexValue.getValue().add(entity.getProperty("CollPropertyDefString"));
    entity.addProperty(new Property(null, "PropertyCompMixedEnumDef", ValueType.COMPLEX, complexValue));
    entity.addProperty(new Property(null, "CollPropertyCompMixedEnumDef", ValueType.COLLECTION_COMPLEX, null));
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESMixEnumDefCollComp/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyEnumString\":\"String2,String3\","
        + "\"CollPropertyEnumString\":[],"
        + "\"PropertyDefString\":\"Test\","
        + "\"CollPropertyDefString\":[],"
        + "\"PropertyCompMixedEnumDef\":{\"PropertyEnumString\":\"String2,String3\","
        + "\"CollPropertyEnumString\":[],"
        + "\"PropertyDefString\":\"Test\",\"CollPropertyDefString\":[]},"
        + "\"CollPropertyCompMixedEnumDef\":[]}",
        resultString);
  }

  @Test
  void nullComplexValueButInDataMapAndNullCollectionsNotInDataMap() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixEnumDefCollComp");
    Entity entity = new Entity();
    entity.setId(URI.create("id"));
    entity.addProperty(new Property(null, "PropertyEnumString", ValueType.ENUM, 6));
    entity.addProperty(new Property(null, "PropertyDefString", ValueType.PRIMITIVE, "Test"));
    entity.addProperty(new Property(null, "PropertyCompMixedEnumDef", ValueType.COMPLEX, null));
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESMixEnumDefCollComp/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyEnumString\":\"String2,String3\","
        + "\"CollPropertyEnumString\":[],"
        + "\"PropertyDefString\":\"Test\","
        + "\"CollPropertyDefString\":[],"
        + "\"PropertyCompMixedEnumDef\":null,"
        + "\"CollPropertyCompMixedEnumDef\":[]}",
        resultString);
  }

  @Test
  void enumAndTypeDefinition() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixEnumDefCollComp");
    Entity entity = new Entity();
    entity.setId(URI.create("id"));
    entity.addProperty(new Property(null, "PropertyEnumString", ValueType.ENUM, 6));
    entity.addProperty(new Property(null, "CollPropertyEnumString", ValueType.COLLECTION_ENUM,
        List.of(2, 4, 6)));
    entity.addProperty(new Property(null, "PropertyDefString", ValueType.PRIMITIVE, "Test"));
    entity.addProperty(new Property(null, "CollPropertyDefString", ValueType.COLLECTION_PRIMITIVE,
        List.of("Test1", "Test2")));
    ComplexValue complexValue = new ComplexValue();
    complexValue.getValue().add(entity.getProperty("PropertyEnumString"));
    complexValue.getValue().add(entity.getProperty("CollPropertyEnumString"));
    complexValue.getValue().add(entity.getProperty("PropertyDefString"));
    complexValue.getValue().add(entity.getProperty("CollPropertyDefString"));
    entity.addProperty(new Property(null, "PropertyCompMixedEnumDef", ValueType.COMPLEX, complexValue));
    entity.addProperty(new Property(null, "CollPropertyCompMixedEnumDef", ValueType.COLLECTION_COMPLEX,
        Collections.singletonList(complexValue)));
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESMixEnumDefCollComp/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyEnumString\":\"String2,String3\","
        + "\"CollPropertyEnumString\":[\"String2\",\"String3\",\"String2,String3\"],"
        + "\"PropertyDefString\":\"Test\","
        + "\"CollPropertyDefString\":[\"Test1\",\"Test2\"],"
        + "\"PropertyCompMixedEnumDef\":{\"PropertyEnumString\":\"String2,String3\","
        + "\"CollPropertyEnumString\":[\"String2\",\"String3\",\"String2,String3\"],"
        + "\"PropertyDefString\":\"Test\",\"CollPropertyDefString\":[\"Test1\",\"Test2\"]},"
        + "\"CollPropertyCompMixedEnumDef\":[{\"PropertyEnumString\":\"String2,String3\","
        + "\"CollPropertyEnumString\":[\"String2\",\"String3\",\"String2,String3\"],"
        + "\"PropertyDefString\":\"Test\",\"CollPropertyDefString\":[\"Test1\",\"Test2\"]}]}",
        resultString);
  }

  @Test
  void entityTwoPrimNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final String resultString = new String(serializerNoMetadata
        .entity(metadata, edmEntitySet.getEntityType(), entity, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\"}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityTwoPrimWithMetadataMinimal() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializer
        .entity(metadata, edmEntitySet.getEntityType(), entity, EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESTwoPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\"}";
        Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entitySetTwoPrimWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    InputStream result = serializerFullMetadata
        .entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
            EntityCollectionSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
                .build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESTwoPrim\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\",\"@odata.id\":\"ESTwoPrim(32766)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":32766,"
        + "\"PropertyString\":\"Test String1\","
        + "\"NavPropertyETAllPrimOne@odata.navigationLink\":\"ESTwoPrim(32766)/NavPropertyETAllPrimOne\","
        + "\"NavPropertyETAllPrimMany@odata.navigationLink\":\"ESTwoPrim(32766)/NavPropertyETAllPrimMany\","
        + "\"#olingo.odata.test1.BAETTwoPrimRTString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTString\","
        + "\"target\":\"ESTwoPrim(32766)/olingo.odata.test1.BAETTwoPrimRTString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollString\","
        + "\"target\":\"ESTwoPrim(32766)/olingo.odata.test1.BAETTwoPrimRTCollString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCTAllPrim\","
        + "\"target\":\"ESTwoPrim(32766)/olingo.odata.test1.BAETTwoPrimRTCTAllPrim\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\","
        + "\"target\":\"ESTwoPrim(32766)/olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\"}"
        + "},"
        + "{\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\",\"@odata.id\":\"ESTwoPrim(-365)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":-365,"
        + "\"PropertyString\":\"Test String2\","
        + "\"NavPropertyETAllPrimOne@odata.navigationLink\":\"ESTwoPrim(-365)/NavPropertyETAllPrimOne\","
        + "\"NavPropertyETAllPrimMany@odata.navigationLink\":\"ESTwoPrim(-365)/NavPropertyETAllPrimMany\","
        + "\"#olingo.odata.test1.BAETTwoPrimRTString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTString\","
        + "\"target\":\"ESTwoPrim(-365)/olingo.odata.test1.BAETTwoPrimRTString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollString\","
        + "\"target\":\"ESTwoPrim(-365)/olingo.odata.test1.BAETTwoPrimRTCollString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCTAllPrim\","
        + "\"target\":\"ESTwoPrim(-365)/olingo.odata.test1.BAETTwoPrimRTCTAllPrim\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\","
        + "\"target\":\"ESTwoPrim(-365)/olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\"}},"
        + "{\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\",\"@odata.id\":\"ESTwoPrim(-32766)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":-32766,"
        + "\"PropertyString\":null,"
        + "\"NavPropertyETAllPrimOne@odata.navigationLink\":\"ESTwoPrim(-32766)/NavPropertyETAllPrimOne\","
        + "\"NavPropertyETAllPrimMany@odata.navigationLink\":\"ESTwoPrim(-32766)/NavPropertyETAllPrimMany\","
        + "\"#olingo.odata.test1.BAETTwoPrimRTString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTString\","
        + "\"target\":\"ESTwoPrim(-32766)/olingo.odata.test1.BAETTwoPrimRTString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollString\","
        + "\"target\":\"ESTwoPrim(-32766)/olingo.odata.test1.BAETTwoPrimRTCollString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCTAllPrim\","
        + "\"target\":\"ESTwoPrim(-32766)/olingo.odata.test1.BAETTwoPrimRTCTAllPrim\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\","
        + "\"target\":\"ESTwoPrim(-32766)/olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\"}},"
        + "{\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\",\"@odata.id\":\"ESTwoPrim(32767)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":32767,"
        + "\"PropertyString\":\"Test String4\","
        + "\"NavPropertyETAllPrimOne@odata.navigationLink\":\"ESAllPrim(32767)\","
        + "\"NavPropertyETAllPrimMany@odata.navigationLink\":\"ESTwoPrim(32767)/NavPropertyETAllPrimMany\","
        + "\"#olingo.odata.test1.BAETTwoPrimRTString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTString\","
        + "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollString\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollString\","
        + "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTCollString\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCTAllPrim\","
        + "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTCTAllPrim\"},"
        + "\"#olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\":"
        + "{\"title\":\"olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\","
        + "\"target\":\"ESTwoPrim(32767)/olingo.odata.test1.BAETTwoPrimRTCollCTAllPrim\"}"       
        + "}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void entityWithStreamMetadataMinimal() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final EntityCollection collection = data.readAll(edmEntitySet);
    InputStream result = serializer.entityCollection(metadata, edmEntitySet.getEntityType(), collection,
        EntityCollectionSerializerOptions.with()
        .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
        .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    // [OData-JSON] 4.5.12: at least one of mediaEditLink/mediaReadLink MUST be in the response when
    // the link does not follow the standard URL conventions, not only at metadata=full. Neither
    // fixture href ("readLink", "http://mediaserver:1234/editLink") is the computed
    // "<entity link>/PropertyStream", so both entities now carry their link at metadata=minimal.
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESWithStream\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"PropertyInt16\":32767,\"PropertyStream@odata.mediaReadLink\":\"readLink\"},"
        + "{\"PropertyInt16\":7,\"PropertyStream@odata.mediaEtag\":\"eTag\","
        + "\"PropertyStream@odata.mediaContentType\":\"image/jpeg\","
        + "\"PropertyStream@odata.mediaEditLink\":\"http://mediaserver:1234/editLink\"}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void entityWithStreamMetadataNone() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final EntityCollection collection = data.readAll(edmEntitySet);
    InputStream result = serializerNoMetadata.entityCollection(metadata, edmEntitySet.getEntityType(), collection,
        EntityCollectionSerializerOptions.with()
        .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
        .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"value\":[{\"PropertyInt16\":32767},"
        + "{\"PropertyInt16\":7}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }  

  @Test
  void entityWithStreamMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final EntityCollection collection = data.readAll(edmEntitySet);
    InputStream result = serializerFullMetadata.entityCollection(metadata, edmEntitySet.getEntityType(), collection,
        EntityCollectionSerializerOptions.with()
        .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
        .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESWithStream\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{"
        + "\"@odata.type\":\"#olingo.odata.test1.ETWithStream\","
        + "\"@odata.id\":\"ESWithStream(32767)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyStream@odata.type\":\"#Stream\","
        + "\"PropertyStream@odata.mediaReadLink\":\"readLink\"},"
        + "{"
        + "\"@odata.type\":\"#olingo.odata.test1.ETWithStream\","
        + "\"@odata.id\":\"ESWithStream(7)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":7,"
        + "\"PropertyStream@odata.type\":\"#Stream\","
        + "\"PropertyStream@odata.mediaEtag\":\"eTag\","
        + "\"PropertyStream@odata.mediaContentType\":\"image/jpeg\","
        + "\"PropertyStream@odata.mediaEditLink\":\"http://mediaserver:1234/editLink\""
        + "}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }  
  
  @Test
  void entitySetTwoPrimNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    final String resultString = new String(serializerNoMetadata
        .entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
            EntityCollectionSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"value\":["
        + "{\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\"},"
        + "{\"PropertyInt16\":-365,\"PropertyString\":\"Test String2\"},"
        + "{\"PropertyInt16\":-32766,\"PropertyString\":null},"
        + "{\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\"}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  /**
   * An {@code ESWithStream} entity whose {@code PropertyStream} link carries the given rel and href.
   * Its computed stream link - this service reads that as "&lt;entity link&gt;/&lt;property name&gt;",
   * see ODataJsonSerializer#isComputedStreamLink - is {@code ESWithStream(1)/PropertyStream}.
   */
  private Entity streamEntity(final String rel, final String href) {
    final Link stream = new Link();
    stream.setRel(rel);
    stream.setHref(href);
    final Entity entity = new Entity();
    entity.setId(URI.create("ESWithStream(1)"));
    entity.addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1));
    entity.addProperty(new Property(null, "PropertyStream", ValueType.PRIMITIVE, stream));
    return entity;
  }

  private String serializeStreamEntity(final ODataSerializer target, final Entity entity) throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final InputStream result = target.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    return new String(result.readAllBytes(), StandardCharsets.UTF_8);
  }

  // [OData-JSON] 3.1.1: control information MUST appear "for cases where actual values are not the
  // same as the computed values" - a link that IS the computed value may be left out at minimal.
  @Test
  void streamPropertyWithComputableReadLinkOmitsItAtMinimalMetadata() throws Exception {
    final Entity entity = streamEntity(Constants.NS_MEDIA_READ_LINK_REL, "ESWithStream(1)/PropertyStream");
    Assertions.assertFalse(serializeStreamEntity(serializer, entity).contains("PropertyStream@odata.mediaReadLink"));
    Assertions.assertTrue(serializeStreamEntity(serializerFullMetadata, entity)
        .contains("\"PropertyStream@odata.mediaReadLink\":\"ESWithStream(1)/PropertyStream\""));
  }

  // [OData-JSON] 4.5.12: a link that does not follow the standard URL conventions MUST be written.
  @Test
  void streamPropertyWithForeignReadLinkKeepsItAtMinimalMetadata() throws Exception {
    final Entity entity = streamEntity(Constants.NS_MEDIA_READ_LINK_REL, "http://mediaserver:1234/readLink");
    Assertions.assertTrue(serializeStreamEntity(serializer, entity)
        .contains("\"PropertyStream@odata.mediaReadLink\":\"http://mediaserver:1234/readLink\""));
  }

  @Test
  void streamPropertyEditLinkFollowsTheSameRule() throws Exception {
    final Entity computable = streamEntity(Constants.NS_MEDIA_EDIT_LINK_REL, "ESWithStream(1)/PropertyStream");
    Assertions.assertFalse(serializeStreamEntity(serializer, computable)
        .contains("PropertyStream@odata.mediaEditLink"));
    final Entity foreign = streamEntity(Constants.NS_MEDIA_EDIT_LINK_REL, "http://mediaserver:1234/editLink");
    Assertions.assertTrue(serializeStreamEntity(serializer, foreign)
        .contains("\"PropertyStream@odata.mediaEditLink\":\"http://mediaserver:1234/editLink\""));
    // A null rel keeps writing an edit link, exactly as the metadata=full-only code did.
    final Entity noRel = streamEntity(null, "http://mediaserver:1234/editLink");
    Assertions.assertTrue(serializeStreamEntity(serializer, noRel)
        .contains("\"PropertyStream@odata.mediaEditLink\":\"http://mediaserver:1234/editLink\""));
  }

  // [OData-JSON] 4.5.12, last sentence: "The media* control information is not written in responses
  // if metadata=none is requested."
  @Test
  void streamPropertyWritesNoControlInformationAtMetadataNone() throws Exception {
    final String resultString = serializeStreamEntity(serializerNoMetadata,
        streamEntity(Constants.NS_MEDIA_READ_LINK_REL, "http://mediaserver:1234/readLink"));
    Assertions.assertEquals("{\"PropertyInt16\":1}", resultString);
  }

  // Nothing is computable for a stream property inside a complex value - the serializer holds a
  // ComplexValue, not an entity - so its link is always written, which [OData-JSON] 3.1.1 permits
  // ("and MAY appear otherwise"). This is a design decision, not a specification quotation.
  @Test
  void streamPropertyOnAComplexValueAlwaysWritesItsLinkAtMinimalMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESStreamOnComplexProp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    final InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertTrue(resultString.contains("\"PropertyCompWithStream\":{"
        + "\"PropertyStream@odata.mediaEtag\":\"eTag\","
        + "\"PropertyStream@odata.mediaContentType\":\"image/jpeg\","
        + "\"PropertyStream@odata.mediaEditLink\":\"http://mediaserver:1234/editLink\""));
  }

  // [OData-JSON] 4.5.12 makes at least one of mediaEditLink/mediaReadLink mandatory in a
  // metadata=full response. A rel that is neither the read-link nor the edit-link rel used to
  // satisfy neither branch and produced no link at all; it now writes an edit link, as a null rel
  // has always done.
  @Test
  void streamPropertyWithAnArbitraryRelStillWritesALinkAtFullMetadata() throws Exception {
    final String resultString = serializeStreamEntity(serializerFullMetadata,
        streamEntity("describedby", "http://mediaserver:1234/editLink"));
    Assertions.assertTrue(resultString.contains(
        "\"PropertyStream@odata.mediaEditLink\":\"http://mediaserver:1234/editLink\""));
    Assertions.assertFalse(resultString.contains("PropertyStream@odata.mediaReadLink"));
  }

  // instanceAnnotSerializer.writeInstanceAnnotationsOnProperties(edmProperty, property, json) runs
  // unconditionally at the top of writeProperty, before both the omit-values early return and the
  // stream branch - so a custom-term annotation on PropertyStream must appear alongside the media*
  // control information, at minimal and full metadata alike. This is a pin, not a new behavior.
  @Test
  void customInstanceAnnotationOnAStreamPropertySerializes() throws Exception {
    final Entity entity = streamEntity(Constants.NS_MEDIA_READ_LINK_REL, "http://mediaserver:1234/readLink");
    final Annotation annotation = new Annotation();
    annotation.setTerm("Core.Description");
    annotation.setType("String");
    annotation.setValue(ValueType.PRIMITIVE, "A custom description");
    entity.getProperty("PropertyStream").getAnnotations().add(annotation);

    final String minimal = serializeStreamEntity(serializer, entity);
    MatcherAssert.assertThat(minimal, CoreMatchers.containsString(
        "\"PropertyStream@Core.Description\":\"A custom description\""));
    MatcherAssert.assertThat(minimal, CoreMatchers.containsString(
        "\"PropertyStream@odata.mediaReadLink\":\"http://mediaserver:1234/readLink\""));

    final String full = serializeStreamEntity(serializerFullMetadata, entity);
    MatcherAssert.assertThat(full, CoreMatchers.containsString(
        "\"PropertyStream@Core.Description\":\"A custom description\""));
  }

  // isPropertyOmittedByOmitValuesPreference carries "&& !isStreamProperty": a stream property is
  // never subject to omit-values=nulls, unlike every other nullable property. Its own control-
  // information writer already writes nothing for a value-less stream link regardless of the
  // preference, so the payload is byte-identical with and without it - this is the Tier 5 interaction
  // the design spec asks to preserve.
  @Test
  void aStreamPropertyIsNeverOmittedByOmitValuesNulls() throws Exception {
    // At minimal metadata, writePropertyType is a no-op, so a passing comparison there cannot tell
    // the guard apart from its absence - both produce byte-identical output regardless of
    // omitNulls. Full metadata makes the guard observable: writePropertyType writes
    // "PropertyStream@odata.type":"#Stream" for a stream property exactly like any other primitive,
    // and only "!isStreamProperty" in isPropertyOmittedByOmitValuesPreference keeps that write (and
    // the property's own control-information call) reachable when the preference is active.
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final Entity entity = new Entity();
    entity.setId(URI.create("ESWithStream(1)"));
    entity.addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1));
    entity.addProperty(new Property(null, "PropertyStream", ValueType.PRIMITIVE, null));

    final String withoutPreference = new String(
        serializerFullMetadata.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String withPreference = new String(
        serializerFullMetadata.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .omitNulls(true)
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(withoutPreference,
        CoreMatchers.containsString("\"PropertyStream@odata.type\":\"#Stream\""));
    Assertions.assertEquals(withoutPreference, withPreference);
  }

  /** An {@code Edm.Stream}-valued property as a custom EDM provider could declare one. */
  private Property streamProperty(final ValueType valueType) {
    final Link stream = new Link();
    stream.setRel(Constants.NS_MEDIA_READ_LINK_REL);
    stream.setHref("http://mediaserver:1234/readLink");
    return new Property("Edm.Stream", "PropertyStream", valueType,
        valueType == ValueType.PRIMITIVE ? stream : List.of(stream));
  }

  // A stream property carries media* control information and no value, so it must never reach the
  // primitive value writer; without the guard the link href would be written as if it were the
  // property's value. Not reachable from tecsvc, but reachable from a custom EDM provider through
  // the public primitive(...) entry point.
  @Test
  void streamTypedPropertyIsRejectedByThePrimitiveEntryPoint() {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final SerializerException e = Assertions.assertThrows(SerializerException.class, () ->
        serializer.primitive(metadata, EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Stream),
            streamProperty(ValueType.PRIMITIVE),
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .keyPath("7").navOrPropertyPath("PropertyStream").build())
                .build()));
    Assertions.assertEquals(SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, e.getMessageKey());
  }

  // [OData-CSDL] section 6 allows Edm.Stream only as a property type, never inside a collection;
  // the shared collection-element writer rejects it rather than writing the bare href.
  @Test
  void streamTypedCollectionIsRejectedByThePrimitiveCollectionEntryPoint() {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
    final SerializerException e = Assertions.assertThrows(SerializerException.class, () ->
        serializer.primitiveCollection(metadata, EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Stream),
            streamProperty(ValueType.COLLECTION_PRIMITIVE),
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .keyPath("7").navOrPropertyPath("PropertyStream").build())
                .build()));
    Assertions.assertEquals(SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, e.getMessageKey());
  }
  @Test
  void entityWithStreamExpand() throws Exception {
      assertThrows(SerializerException.class, () -> {
          final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESWithStream");
          final EntityCollection collection = data.readAll(edmEntitySet);
          final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
          ExpandSelectMock.mockExpandItem(edmEntitySet, "PropertyStream")));
          serializer.entityCollection(metadata, edmEntitySet.getEntityType(), collection,
          EntityCollectionSerializerOptions.with()
          .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
          .expand(expand).build()).getContent();
      });
  }
  
  @Test
  void entityMedia() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMedia");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final String resultString = new String(serializer.entity(metadata, edmEntitySet.getEntityType(),
        entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESMedia/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.mediaEtag\":\"W/\\\"1\\\"\","
        + "\"@odata.mediaContentType\":\"image/svg+xml\","
        + "\"@odata.mediaEditLink\":\"ESMedia(1)/$value\","
        + "\"PropertyInt16\":1}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entitySetMedia() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMedia");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    final String resultString = new String(serializer.entityCollection(metadata,
        edmEntitySet.getEntityType(), entitySet,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build()).build())
            .getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESMedia\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":["
        + "{\"@odata.mediaEtag\":\"W/\\\"1\\\"\",\"@odata.mediaContentType\":\"image/svg+xml\","
        + "\"@odata.mediaEditLink\":\"ESMedia(1)/$value\",\"PropertyInt16\":1},"
        + "{\"@odata.mediaEtag\":\"W/\\\"2\\\"\",\"@odata.mediaContentType\":\"image/svg+xml\","
        + "\"@odata.mediaEditLink\":\"ESMedia(2)/$value\",\"PropertyInt16\":2},"
        + "{\"@odata.mediaEtag\":\"W/\\\"3\\\"\",\"@odata.mediaContentType\":\"image/svg+xml\","
        + "\"@odata.mediaEditLink\":\"ESMedia(3)/$value\",\"PropertyInt16\":3},"
        + "{\"@odata.mediaEtag\":\"W/\\\"4\\\"\",\"@odata.mediaContentType\":\"image/svg+xml\","
        + "\"@odata.mediaEditLink\":\"ESMedia(4)/$value\",\"PropertyInt16\":4}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityMediaWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMedia");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.setMediaETag("W/\\\"08D25949E3BFB7AB\\\"");
    InputStream result = serializerFullMetadata
        .entity(metadata, edmEntitySet.getEntityType(), entity,
            EntitySerializerOptions.with().contextURL(ContextURL.with()
                .entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESMedia/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.mediaEtag\":\"W/\\\\\\\"08D25949E3BFB7AB\\\\\\\"\",\"@odata.mediaContentType\":\"image/svg+xml\","
        + "\"@odata.mediaEditLink\":\"ESMedia(1)/$value\","
        + "\"@odata.type\":\"#olingo.odata.test1.ETMedia\",\"@odata.id\":\"ESMedia(1)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":1,"
        + "\"NavPropertyETKeyNavOne@odata.navigationLink\":\"ESMedia(1)/NavPropertyETKeyNavOne\"}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void primitiveValuesAllNull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllNullable");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    final String resultString = new String(serializer.entityCollection(metadata,
        edmEntitySet.getEntityType(), entitySet,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build()).build())
            .getContent().readAllBytes(), StandardCharsets.UTF_8);

    final String expected = "{\"@odata.context\":\"$metadata#ESAllNullable\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"PropertyKey\":1,"
        + "\"PropertyInt16\":null,\"PropertyString\":null,\"PropertyBoolean\":null,\"PropertyByte\":null,"
        + "\"PropertySByte\":null,\"PropertyInt32\":null,\"PropertyInt64\":null,\"PropertySingle\":null,"
        + "\"PropertyDouble\":null,\"PropertyDecimal\":null,\"PropertyBinary\":null,\"PropertyDate\":null,"
        + "\"PropertyDateTimeOffset\":null,\"PropertyDuration\":null,\"PropertyGuid\":null,\"PropertyTimeOfDay\":null,"
        + "\"CollPropertyString\":[\"spiderman@comic.com\",null,\"spidergirl@comic.com\"],"
        + "\"CollPropertyBoolean\":[true,null,false],\"CollPropertyByte\":[50,null,249],"
        + "\"CollPropertySByte\":[-120,null,126],\"CollPropertyInt16\":[1000,null,30112],"
        + "\"CollPropertyInt32\":[23232323,null,10000001],\"CollPropertyInt64\":[929292929292,null,444444444444],"
        + "\"CollPropertySingle\":[1790.0,null,3210.0],\"CollPropertyDouble\":[-17900.0,null,3210.0],"
        + "\"CollPropertyDecimal\":"
        + "[12,null,1234],\"CollPropertyBinary\":[\"q83v\",null,\"VGeJ\"],\"CollPropertyDate\":"
        + "[\"1958-12-03\",null,\"2013-06-25\"],\"CollPropertyDateTimeOffset\":[\"2015-08-12T03:08:34Z\",null,"
        + "\"1948-02-17T09:09:09Z\"],\"CollPropertyDuration\":[\"PT13S\",null,\"PT1H0S\"],\"CollPropertyGuid\":"
        + "[\"ffffff67-89ab-cdef-0123-456789aaaaaa\",null,\"cccccc67-89ab-cdef-0123-456789cccccc\"],"
        + "\"CollPropertyTimeOfDay\":[\"04:14:13\",null,\"00:37:13\"]}]}";

    Assertions.assertEquals(expected, resultString);
  }

  @Test
  void select() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final SelectItem selectItem1 = ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyDate");
    final SelectItem selectItem2 = ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyBoolean");
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(
        selectItem1, selectItem2, selectItem2));
    InputStream result = serializer
        .entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, null, select))
                    .suffix(Suffix.ENTITY).build())
                .select(select)
                .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESAllPrim(PropertyInt16,PropertyBoolean,PropertyDate)/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.id\":\"ESAllPrim(32767)\",\"PropertyInt16\":32767,"
        + "\"PropertyBoolean\":true,\"PropertyDate\":\"2012-12-03\"}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void selectAll() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final SelectItem selectItem1 = ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyString");
    SelectItem selectItem2 = Mockito.mock(SelectItem.class);
    Mockito.when(selectItem2.isStar()).thenReturn(true);
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(selectItem1, selectItem2));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .select(select)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESTwoPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\"}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  /** OLINGO-1550: Key properties absent from entity data (e.g. $apply=groupby) should not cause
   *  MISSING_PROPERTY errors when addKeyPropertiesToSelected forces them into the selected set. */
  @Test
  void selectWithAbsentKeyPropertyGroupby() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    // Create entity WITHOUT the key property (PropertyInt16), simulating $apply=groupby result
    final Entity entity = new Entity();
    entity.setId(URI.create("ESAllPrim(1)"));
    entity.addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, "groupby result"));
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyString")));
    // Should NOT throw SerializerException with MISSING_PROPERTY
    InputStream result = serializer.entity(metadata, entityType, entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .select(select)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    // Only PropertyString should be serialized — key not forced because it's absent from entity
    Assertions.assertTrue(resultString.contains("\"PropertyString\""));
    Assertions.assertFalse(resultString.contains("\"PropertyInt16\""));
  }

  @Test
  void selectComplex() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESFourKeyAlias");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final EntityCollection entitySet = data.readAll(edmEntitySet);
   final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyInt16"),
        ExpandSelectMock.mockSelectItem(edmEntitySet,"PropertyCompComp", "PropertyComp", "PropertyString")));
    InputStream result = serializer
        .entityCollection(metadata, entityType, entitySet,
            EntityCollectionSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, null, select))
                    .build())
                .select(select)
                .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{"
        +     "\"@odata.context\":\"$metadata#ESFourKeyAlias"
        +        "(PropertyInt16,PropertyCompComp/PropertyComp/PropertyString)\"," 
        +     "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        +     "\"value\":[" 
        +     "{" 
        +         "\"@odata.id\":\""
        +         "ESFourKeyAlias(PropertyInt16=1,KeyAlias1=11,KeyAlias2='Num11',KeyAlias3='Num111')\"," 
        +         "\"PropertyInt16\":1," 
        +         "\"PropertyCompComp\":{" 
        +             "\"PropertyComp\":{" 
        +             "\"@odata.type\":\"#olingo.odata.test1.CTBase\"," 
        +             "\"PropertyString\":\"Num111\"" 
        +     "}}}]}";

   Assertions.assertEquals(expected, resultString);
  }
  
  @Test
  void selectExtendedComplexType() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESFourKeyAlias");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    InputStream result = serializer
        .entityCollection(metadata, entityType, entitySet,
            EntityCollectionSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
                .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);

    final String expected = "{"
        + "\"@odata.context\":\"$metadata#ESFourKeyAlias\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{"
        + "\"PropertyInt16\":1,"
        + "\"PropertyComp\":{"
        + "\"PropertyInt16\":11,"
        + "\"PropertyString\":\"Num11\""
        + "},"
        + "\"PropertyCompComp\":{"
        + "\"PropertyComp\":{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTBase\","
        + "\"PropertyInt16\":111,"
        + "\"PropertyString\":\"Num111\","
        + "\"AdditionalPropString\":\"Test123\""
        + "}}}]}";

    Assertions.assertEquals(expected, resultString);
  }  

  @Test
  void selectComplexTwice() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESFourKeyAlias");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyComp", "PropertyString"),
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyCompComp", "PropertyComp")));
    final String resultString = new String(serializer
        .entityCollection(metadata, entityType, entitySet,
            EntityCollectionSerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, null, select))
                    .build())
                .select(select)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);

    String expected = "{"
            + "\"@odata.context\":\"$metadata#ESFourKeyAlias"
            +   "(PropertyInt16,PropertyComp/PropertyString,PropertyCompComp/PropertyComp)\","
            + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
            + "\"value\":[{"
                + "\"@odata.id\":\"ESFourKeyAlias(PropertyInt16=1,KeyAlias1=11,KeyAlias2='Num11',KeyAlias3='Num111')\","
                + "\"PropertyInt16\":1,\"PropertyComp\":{"
                    + "\"PropertyString\":\"Num11\""
                + "},"
                + "\"PropertyCompComp\":{"
                    + "\"PropertyComp\":{"
                        + "\"@odata.type\":\"#olingo.odata.test1.CTBase\","
                        + "\"PropertyInt16\":111,"
                        + "\"PropertyString\":\"Num111\","
                        + "\"AdditionalPropString\":\"Test123\""
            + "}}}]}";
    
    Assertions.assertEquals(expected, resultString);
  }

  @Test
  void selectComplexNestedCollectionOfComplexWithMetadataFull() throws Exception{
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompCollComp");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    InputStream result = serializerFullMetadata
        .entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
             EntityCollectionSerializerOptions.with()
                 .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
                 .build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESCompCollComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"@odata.type\":\"#olingo.odata.test1.ETCompCollComp\","
        + "\"@odata.id\":\"ESCompCollComp(32767)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":32767,"
        + "\"PropertyComp\":{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTCompCollComp\","
        + "\"CollPropertyComp@odata.type\":\"#Collection(olingo.odata.test1.CTTwoPrim)\","
        + "\"CollPropertyComp\":["
        + "{" 
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":555,"
        + "\"PropertyString\":\"1 Test Complex in Complex Property\""
        + "},{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":666,"
        + "\"PropertyString\":\"2 Test Complex in Complex Property\""
        + "},{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":777,"
        + "\"PropertyString\":\"3 Test Complex in Complex Property\""
        + "}]}},{"
        + "\"@odata.type\":\"#olingo.odata.test1.ETCompCollComp\","
        + "\"@odata.id\":\"ESCompCollComp(12345)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":12345,"
        + "\"PropertyComp\":{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTCompCollComp\","
        + "\"CollPropertyComp@odata.type\":\"#Collection(olingo.odata.test1.CTTwoPrim)\","
        + "\"CollPropertyComp\":["
        + "{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":888,"
        + "\"PropertyString\":\"11 Test Complex in Complex Property\""
        + "},{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":999,"
        + "\"PropertyString\":\"12 Test Complex in Complex Property\""
        + "},{"
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":0,"
        + "\"PropertyString\":\"13 Test Complex in Complex Property\""
        + "}]}}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void selectComplexNestedCollectionOfComplexWithMetadataMinimal() throws Exception{
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompCollComp");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    InputStream result = serializer
        .entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
             EntityCollectionSerializerOptions.with()
                 .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
                 .build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESCompCollComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{"
        + "\"PropertyInt16\":32767,"
        + "\"PropertyComp\":{"
        + "\"CollPropertyComp\":["
        + "{" 
        + "\"PropertyInt16\":555,"
        + "\"PropertyString\":\"1 Test Complex in Complex Property\""
        + "},{"
        + "\"PropertyInt16\":666,"
        + "\"PropertyString\":\"2 Test Complex in Complex Property\""
        + "},{"
        + "\"PropertyInt16\":777,"
        + "\"PropertyString\":\"3 Test Complex in Complex Property\""
        + "}]}},{"
        + "\"PropertyInt16\":12345,"
        + "\"PropertyComp\":{"
        + "\"CollPropertyComp\":["
        + "{"
        + "\"PropertyInt16\":888,"
        + "\"PropertyString\":\"11 Test Complex in Complex Property\""
        + "},{"
        + "\"PropertyInt16\":999,"
        + "\"PropertyString\":\"12 Test Complex in Complex Property\""
        + "},{"
        + "\"PropertyInt16\":0,"
        + "\"PropertyString\":\"13 Test Complex in Complex Property\""
        + "}]}}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void selectComplexNestedCollectionOfComplexWithMetadataNone() throws Exception{
    final String METADATA_TEXT = "@odata.";
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompCollComp");
    final EntityCollection entitySet = data.readAll(edmEntitySet);
    InputStream result = serializerNoMetadata
        .entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
            EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
      Assertions.assertFalse(resultString.contains(METADATA_TEXT));
  }

  @Test
  void selectMissingId() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    entity.setId(null);
    final SelectItem selectItem1 = ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyDate");
    final SelectItem selectItem2 = ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyBoolean");
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(
        selectItem1, selectItem2, selectItem2));
      InputStream result = serializer.entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, null, select))
                    .suffix(Suffix.ENTITY).build())
                .select(select)
                .build()).getContent();
          Assertions.assertNotNull(result);   
          final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
           Assertions.assertEquals(  "{\"@odata.context\":\"$metadata#ESAllPrim(PropertyInt16,"
		   + "PropertyBoolean,PropertyDate)/$entity\","+
           "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\",\"@odata.id\":\"ESAllPrim(32767)\","+
            "\"PropertyInt16\":32767,\"PropertyBoolean\":true,\"PropertyDate\":\"2012-12-03\"}",
          resultString);   
  }

  @Test
  void expand() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(3);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETAllPrimOne")));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESTwoPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\","
        + "\"NavPropertyETAllPrimOne\":{"
        + "\"PropertyInt16\":32767,"
        + "\"PropertyString\":\"First Resource - positive values\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,"
        + "\"PropertySByte\":127,"
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":9223372036854775807,"
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDecimal\":34,"
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate\":\"2012-12-03\","
        + "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyTimeOfDay\":\"03:26:05\"}}",
        resultString);
  }

  @Test
  void expandSelect() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(3);
    final SelectOption select = ExpandSelectMock.mockSelectOption(Collections.singletonList(
        ExpandSelectMock.mockSelectItem(entityContainer.getEntitySet("ESAllPrim"), "PropertyDate")));
    ExpandItem expandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETAllPrimOne");
    Mockito.when(expandItem.getSelectOption()).thenReturn(select);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(expandItem));
    final String resultString = new String(serializer
        .entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, expand, select))
                    .suffix(Suffix.ENTITY).build())
                .expand(expand)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"$metadata#ESTwoPrim(PropertyInt16,"
		+ "NavPropertyETAllPrimOne(PropertyInt16,PropertyDate))/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\","
        + "\"NavPropertyETAllPrimOne\":{\"@odata.id\":\"ESAllPrim(32767)\","
		+ "\"PropertyInt16\":32767,\"PropertyDate\":\"2012-12-03\"}}",
        resultString);
  }

  @Test
  void expandAll() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final ExpandItem expandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETTwoPrimOne");
    ExpandItem expandItemAll = Mockito.mock(ExpandItem.class);
    Mockito.when(expandItemAll.isStar()).thenReturn(true);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(List.of(
        expandItem, expandItem, expandItemAll));
    final SelectOption select = ExpandSelectMock.mockSelectOption(Collections.singletonList(
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertySByte")));
    final String resultString = new String(serializer
        .entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, expand, select))
                    .suffix(Suffix.ENTITY).build())
                .expand(expand)
                .select(select)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"$metadata#ESAllPrim(PropertyInt16,PropertySByte,"
        + "NavPropertyETTwoPrimOne(),NavPropertyETTwoPrimMany())/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.id\":\"ESAllPrim(32767)\",\"PropertyInt16\":32767,"
        + "\"PropertySByte\":127,"
        + "\"NavPropertyETTwoPrimOne\":{\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\"},"
        + "\"NavPropertyETTwoPrimMany\":[{\"PropertyInt16\":-365,\"PropertyString\":\"Test String2\"}]}",
        resultString);
  }

  @Test
  void expandNoData() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    ExpandItem expandItemAll = Mockito.mock(ExpandItem.class);
    Mockito.when(expandItemAll.isStar()).thenReturn(true);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(expandItemAll));
    final SelectOption select = ExpandSelectMock.mockSelectOption(Collections.singletonList(
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyTimeOfDay")));
    final String resultString = new String(serializer
        .entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, expand, select))
                    .suffix(Suffix.ENTITY).build())
                .expand(expand)
                .select(select)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"$metadata#ESAllPrim(PropertyInt16,PropertyTimeOfDay,"
        + "NavPropertyETTwoPrimOne(),NavPropertyETTwoPrimMany())/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.id\":\"ESAllPrim(-32768)\",\"PropertyInt16\":-32768,"
        + "\"PropertyTimeOfDay\":\"23:49:14\","
        + "\"NavPropertyETTwoPrimOne\":null,\"NavPropertyETTwoPrimMany\":[]}",
        resultString);
  }

  @Test
  void expandTwoLevels() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final EdmEntitySet innerEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    ExpandItem expandItemSecond = Mockito.mock(ExpandItem.class);
    Mockito.when(expandItemSecond.isStar()).thenReturn(true);
    final ExpandOption expandInner = ExpandSelectMock.mockExpandOption(Collections.singletonList(expandItemSecond));
    ExpandItem expandItemFirst = ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETAllPrimMany");
    Mockito.when(expandItemFirst.getExpandOption()).thenReturn(expandInner);
    final SelectOption select = ExpandSelectMock.mockSelectOption(Collections.singletonList(
        ExpandSelectMock.mockSelectItem(innerEntitySet, "PropertyInt32")));
    Mockito.when(expandItemFirst.getSelectOption()).thenReturn(select);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(expandItemFirst));
    final String resultString = new String(serializer
        .entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, expand, select))
                    .suffix(Suffix.ENTITY).build())
                .expand(expand)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"$metadata#ESTwoPrim(PropertyInt16,"
        + "NavPropertyETAllPrimMany(PropertyInt16,PropertyInt32,"
        + "NavPropertyETTwoPrimOne(),NavPropertyETTwoPrimMany()))/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":-365,\"PropertyString\":\"Test String2\","
        + "\"NavPropertyETAllPrimMany\":["
        + "{\"@odata.id\":\"ESAllPrim(-32768)\",\"PropertyInt16\":-32768,\"PropertyInt32\":-2147483648,"
        + "\"NavPropertyETTwoPrimOne\":null,\"NavPropertyETTwoPrimMany\":[]},"
        + "{\"@odata.id\":\"ESAllPrim(0)\",\"PropertyInt16\":0,\"PropertyInt32\":0,\"NavPropertyETTwoPrimOne\":{"
        + "\"@odata.type\":\"#olingo.odata.test1.ETBase\",\"PropertyInt16\":111,"
        + "\"PropertyString\":\"TEST A\",\"AdditionalPropertyString_5\":\"TEST A 0815\"},"
        + "\"NavPropertyETTwoPrimMany\":["
        + "{\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\"},"
        + "{\"PropertyInt16\":-32766,\"PropertyString\":null},"
        + "{\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\"}]}]}",
        resultString);
  }
  
  @Test
  void expandStarTwoLevels() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final EdmEntitySet innerEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    ExpandItem expandItem = Mockito.mock(ExpandItem.class);
    Mockito.when(expandItem.isStar()).thenReturn(true);
    LevelsExpandOption levels = Mockito.mock(LevelsExpandOption.class);
    Mockito.when(levels.getValue()).thenReturn(2);
    Mockito.when(expandItem.getLevelsOption()).thenReturn(levels);
    final SelectOption select = ExpandSelectMock.mockSelectOption(Collections.singletonList(
        ExpandSelectMock.mockSelectItem(innerEntitySet, "PropertyInt32")));
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(expandItem));
    final String resultString = new String(serializer
        .entity(metadata, entityType, entity,
            EntitySerializerOptions.with()
                .contextURL(ContextURL.with().entitySet(edmEntitySet)
                    .selectList(helper.buildContextURLSelectList(entityType, expand, select))
                    .suffix(Suffix.ENTITY).build())
                .expand(expand)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESTwoPrim(PropertyInt16,"
        + "NavPropertyETAllPrimOne(),NavPropertyETAllPrimMany())/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":-365,\"PropertyString\":\"Test String2\","
        + "\"NavPropertyETAllPrimOne\":null,"
        + "\"NavPropertyETAllPrimMany\":["
        + "{\"PropertyInt16\":-32768,\"PropertyString\":\"Second Resource - negative values\","
        + "\"PropertyBoolean\":false,\"PropertyByte\":0,\"PropertySByte\":-128,\"PropertyInt32\":-2147483648,"
        + "\"PropertyInt64\":-9223372036854775808,\"PropertySingle\":-1.79E8,\"PropertyDouble\":-179000.0,"
        + "\"PropertyDecimal\":-34,\"PropertyBinary\":\"ASNFZ4mrze8=\",\"PropertyDate\":\"2015-11-05\","
        + "\"PropertyDateTimeOffset\":\"2005-12-03T07:17:08Z\",\"PropertyDuration\":\"PT9S\","
        + "\"PropertyGuid\":\"76543201-23ab-cdef-0123-456789dddfff\",\"PropertyTimeOfDay\":\"23:49:14\","
        + "\"NavPropertyETTwoPrimOne\":null,\"NavPropertyETTwoPrimMany\":[]},"
        + "{\"PropertyInt16\":0,\"PropertyString\":\"\",\"PropertyBoolean\":false,\"PropertyByte\":0,"
        + "\"PropertySByte\":0,\"PropertyInt32\":0,\"PropertyInt64\":0,\"PropertySingle\":0.0,"
        + "\"PropertyDouble\":0.0,\"PropertyDecimal\":0,\"PropertyBinary\":\"\","
        + "\"PropertyDate\":\"1970-01-01\",\"PropertyDateTimeOffset\":\"2005-12-03T00:00:00Z\","
        + "\"PropertyDuration\":\"PT0S\",\"PropertyGuid\":\"76543201-23ab-cdef-0123-456789cccddd\","
        + "\"PropertyTimeOfDay\":\"00:01:01\",\"NavPropertyETTwoPrimOne\":{"
        + "\"@odata.type\":\"#olingo.odata.test1.ETBase\",\"PropertyInt16\":111,"
        + "\"PropertyString\":\"TEST A\",\"AdditionalPropertyString_5\":\"TEST A 0815\"},"
        + "\"NavPropertyETTwoPrimMany\":["
        + "{\"PropertyInt16\":32766,\"PropertyString\":\"Test String1\"},"
        + "{\"PropertyInt16\":-32766,\"PropertyString\":null},"
        + "{\"PropertyInt16\":32767,\"PropertyString\":\"Test String4\"}]}]}",
        resultString);
  }

  @Test
  void expandWithNextLink() throws Exception {

    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final EdmEntitySet innerEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final EntityCollection innerEntities = data.readAll(innerEntitySet);
    innerEntities.setNext(URI.create("/next"));
    final ExpandItem expandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETAllPrimMany");
    final List<ExpandItem> expandItems = new ArrayList<>();
    expandItems.add(expandItem);

    final ExpandOption expandOption = ExpandSelectMock.mockExpandOption(expandItems);
    final Link link = new Link();
    link.setTitle("NavPropertyETAllPrimMany");
    link.setInlineEntitySet(innerEntities);
    entity.getNavigationLinks().add(link);


    final ContextURL build = ContextURL.with().entitySet(edmEntitySet)
            .selectList(helper.buildContextURLSelectList(entityType, expandOption, null))
            .suffix(Suffix.ENTITY).build();
    final String resultString = new String(serializerV401
            .entity(metadata, entityType, entity,
                    EntitySerializerOptions.with()
                            .contextURL(build)
                            .expand(expandOption)
                            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);


    final Matcher<String> stringMatcher = CoreMatchers.endsWith("}],"
            + "\"NavPropertyETAllPrimMany@nextLink\":\"/next\"}");

    final boolean matchResult = stringMatcher.matches(resultString);
    Assertions.assertTrue(matchResult);

  }

  @Test
  void primitiveProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializer
        .primitive(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName())
                    .build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESAllPrim(32767)/PropertyString\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":\"First Resource - positive values\"}",
        resultString);
  }

  @Test
  void primitivePropertyNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerNoMetadata
        .primitive(metadata, (EdmPrimitiveType) edmProperty.getType(), property, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"value\":\"First Resource - positive values\"}", resultString);
  }

  @Test
  void primitivePropertyWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType()
        .getProperty("PropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0)
        .getProperty(edmProperty.getName());
    final String resultString = new String(serializerFullMetadata
            .primitive(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
                PrimitiveSerializerOptions.with()
                    .contextURL(ContextURL.with().entitySet(edmEntitySet)
                        .keyPath("32767")
                        .navOrPropertyPath(edmProperty.getName()).build())
                    .build())
            .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals(
        "{\"@odata.context\":\"../$metadata#ESAllPrim(32767)/PropertyString\","
            + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
            + "\"value\":\"First Resource - positive values\"}",
        resultString);
  }

  @Test
  void primitivePropertyNull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyString");
    final Property property = new Property("Edm.String", edmProperty.getName(), ValueType.PRIMITIVE, null);
    final String resultString = new String(
        serializer.primitive(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
        PrimitiveSerializerOptions.with()
            .contextURL(ContextURL.with()
                .entitySet(edmEntitySet).keyPath("4242").navOrPropertyPath(edmProperty.getName())
                .build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals(
        "{\"@odata.context\":\"../$metadata#ESAllPrim(4242)/PropertyString\","
            +"\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\",\"value\":null}",
        resultString);
  }

  @Test
  void primitiveCollectionProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());

    final String resultString = new String(serializer
        .primitiveCollection(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("1").navOrPropertyPath(edmProperty.getName())
                    .build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESCollAllPrim(1)/CollPropertyString\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[\"Employee1@company.example\",\"Employee2@company.example\",\"Employee3@company.example\"]}",
        resultString);
  }

  @Test
  void primitiveCollectionNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerNoMetadata
        .primitiveCollection(metadata, (EdmPrimitiveType) edmProperty.getType(), property, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"value\":[\"Employee1@company.example\","
        + "\"Employee2@company.example\",\"Employee3@company.example\"]}",
        resultString);
  }

  @Test
  void primitiveCollectionPropertyWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());

    final String resultString = new String(serializerFullMetadata
                .primitiveCollection(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
                        PrimitiveSerializerOptions.with()
                                .contextURL(ContextURL.with()
                                        .entitySet(edmEntitySet).keyPath("1").navOrPropertyPath(edmProperty.getName())
                                        .build())
                                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"../$metadata#ESCollAllPrim(1)/CollPropertyString\"," +
                    "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\"," +
                    "\"@odata.type\":\"#Collection(String)\",\"value\":[\"Employee1@company.example\"," +
                    "\"Employee2@company.example\",\"Employee3@company.example\"]}", resultString);
  }

  @Test
  void primitiveCollectionPropertyWithCount() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyString");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    property.setCount(property.asCollection().size());

    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);

    final String resultString = new String(serializer
        .primitiveCollection(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("1").navOrPropertyPath(edmProperty.getName())
                    .build())
                .count(countOption)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESCollAllPrim(1)/CollPropertyString\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.count\":3,"
        + "\"value\":[\"Employee1@company.example\",\"Employee2@company.example\",\"Employee3@company.example\"]}",
        resultString);
  }

  @Test
  void complexProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty("PropertyComp");

    final String resultString = new String(serializer
        .complex(metadata, (EdmComplexType) edmProperty.getType(), property,
            ComplexSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName())
                    .build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESMixPrimCollComp(32767)/PropertyComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":111,\"PropertyString\":\"TEST A\"}",
        resultString);
  }

  @Test
  void complexPropertyNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty("PropertyComp");
    final String resultString = new String(serializerNoMetadata
        .complex(metadata, (EdmComplexType) edmProperty.getType(), property, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"PropertyInt16\":111,\"PropertyString\":\"TEST A\"}", resultString);
  }

  @Test
  void complexPropertyWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty("PropertyComp");
    final String resultString = new String(serializerFullMetadata
             .complex(metadata, (EdmComplexType) edmProperty.getType(), property,
                    ComplexSerializerOptions.with()
                            .contextURL(ContextURL.with()
                                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName())
                                        .build()).build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"../$metadata#ESMixPrimCollComp(32767)/PropertyComp\"," +
                "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\"," +
                "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\"," +
                "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":111," +
                "\"PropertyString\":\"TEST A\",\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":"
                + "\"ESTwoKeyNav(PropertyInt16=1,PropertyString='1')\"}",resultString);
  }

  @Test
  void complexCollectionProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());

    final String resultString = new String(serializer
        .complexCollection(metadata, (EdmComplexType) edmProperty.getType(), property,
            ComplexSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName())
                    .build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESMixPrimCollComp(32767)/CollPropertyComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"PropertyInt16\":123,\"PropertyString\":\"TEST 1\"},"
        + "{\"PropertyInt16\":456,\"PropertyString\":\"TEST 2\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTBase\",\"PropertyInt16\":789,"
        + "\"PropertyString\":\"TEST 3\",\"AdditionalPropString\":\"ADD TEST\"}]}",
        resultString);
  }

  @Test
  void complexCollectionPropertyNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerNoMetadata
        .complexCollection(metadata, (EdmComplexType) edmProperty.getType(), property, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"value\":[{\"PropertyInt16\":123,\"PropertyString\":\"TEST 1\"},"
        + "{\"PropertyInt16\":456,\"PropertyString\":\"TEST 2\"},"
        + "{\"PropertyInt16\":789,\"PropertyString\":\"TEST 3\",\"AdditionalPropString\":\"ADD TEST\"}]}",
        resultString);
  }

  @Test
  void complexCollectionPropertyWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerFullMetadata
            .complexCollection(metadata, (EdmComplexType) edmProperty.getType(),
                property, ComplexSerializerOptions.with()
                    .contextURL(ContextURL.with().entitySet(edmEntitySet)
                        .keyPath("32767")
                        .navOrPropertyPath(edmProperty.getName()).build())
                    .build())
            .getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"../$metadata#ESMixPrimCollComp(32767)/CollPropertyComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#Collection(olingo.odata.test1.CTTwoPrim)\","
        + "\"value\":[{\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":123,"
        + "\"PropertyString\":\"TEST 1\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":456,"
        + "\"PropertyString\":\"TEST 2\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTBase\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":789,"
        + "\"PropertyString\":\"TEST 3\",\"AdditionalPropString\":\"ADD TEST\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\"}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void complexCollectionPropertyWithCount() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    property.setCount(property.asCollection().size());

    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);

    final String resultString = new String(serializer
        .complexCollection(metadata, (EdmComplexType) edmProperty.getType(), property,
            ComplexSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName())
                    .build())
                .count(countOption)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESMixPrimCollComp(32767)/CollPropertyComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.count\":3,"
        + "\"value\":[{\"PropertyInt16\":123,\"PropertyString\":\"TEST 1\"},"
        + "{\"PropertyInt16\":456,\"PropertyString\":\"TEST 2\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTBase\",\"PropertyInt16\":789,"
        + "\"PropertyString\":\"TEST 3\",\"AdditionalPropString\":\"ADD TEST\"}]}",
        resultString);
  }

  @Test
  void entityReference() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);

    final SerializerResult serializerResult = serializer.reference(metadata, edmEntitySet, entity,
        ReferenceSerializerOptions.with().contextURL(ContextURL.with().suffix(Suffix.REFERENCE).build()).build());
    final String resultString = new String(serializerResult.getContent().readAllBytes(), StandardCharsets.UTF_8);

    Assertions.assertEquals("{\"@odata.context\":\"../$metadata#$ref\","
        + "\"@odata.id\":\"ESAllPrim(32767)\"}",
        resultString);
  }

  @Test
  void entityReferenceNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final String resultString = new String(
        serializerNoMetadata.reference(metadata, edmEntitySet, entity, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.id\":\"ESAllPrim(32767)\"}", resultString);
  }

  @Test
  void entityCollectionReference() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entityCollection = data.readAll(edmEntitySet);

    final SerializerResult serializerResult = serializer.referenceCollection(metadata,
        edmEntitySet,
        entityCollection,
        ReferenceCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().asCollection().suffix(Suffix.REFERENCE).build())
            .build());

    final String resultString = new String(serializerResult.getContent().readAllBytes(), StandardCharsets.UTF_8);

    Assertions.assertEquals("{\"@odata.context\":\"../$metadata#Collection($ref)\","
        + "\"value\":[{\"@odata.id\":\"ESAllPrim(32767)\"},"
        + "{\"@odata.id\":\"ESAllPrim(-32768)\"},"
        + "{\"@odata.id\":\"ESAllPrim(0)\"},{\"@odata.id\":\"ESAllPrim(10)\"}]}",
        resultString);
  }

  @Test
  void entityCollectionReferenceEmpty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entityCollection = new EntityCollection();

    final SerializerResult serializerResult = serializer.referenceCollection(metadata,
        edmEntitySet, entityCollection,
        ReferenceCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().asCollection().suffix(Suffix.REFERENCE).build())
            .build());

    final String resultString = new String(serializerResult.getContent().readAllBytes(), StandardCharsets.UTF_8);

    Assertions.assertEquals("{\"@odata.context\":\"../$metadata#Collection($ref)\","
        + "\"value\":[]}", resultString);
  }

  @Test
  void entityCollectionReferenceEmptyNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EntityCollection entityCollection = new EntityCollection();
    final String resultString = new String(serializerNoMetadata
        .referenceCollection(metadata, edmEntitySet, entityCollection, null)
        .getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"value\":[]}", resultString);
  }

  @Test
  void entityIEE754Compatible() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializerIEEECompatible.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"$metadata#ESAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":32767,"
        + "\"PropertyString\":\"First Resource - positive values\","
        + "\"PropertyBoolean\":true,"
        + "\"PropertyByte\":255,"
        + "\"PropertySByte\":127,"
        + "\"PropertyInt32\":2147483647,"
        + "\"PropertyInt64\":\"" + Long.MAX_VALUE + "\","
        + "\"PropertySingle\":1.79E20,"
        + "\"PropertyDouble\":-1.79E19,"
        + "\"PropertyDecimal\":\"34\","
        + "\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate\":\"2012-12-03\","
        + "\"PropertyDateTimeOffset\":\"2012-12-03T07:16:23Z\","
        + "\"PropertyDuration\":\"PT6S\","
        + "\"PropertyGuid\":\"01234567-89ab-cdef-0123-456789abcdef\","
        + "\"PropertyTimeOfDay\":\"03:26:05\""
        + "}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void entityCollAllPrimIEEE754Compatible() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializerIEEECompatible.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().serviceRoot(URI.create("http://host/service/"))
                .entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{"
        + "\"@odata.context\":\"http://host/service/$metadata#ESCollAllPrim/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"PropertyInt16\":1,"
        + "\"CollPropertyString\":"
        + "[\"Employee1@company.example\",\"Employee2@company.example\",\"Employee3@company.example\"],"
        + "\"CollPropertyBoolean\":[true,false,true],"
        + "\"CollPropertyByte\":[50,200,249],"
        + "\"CollPropertySByte\":[-120,120,126],"
        + "\"CollPropertyInt16\":[1000,2000,30112],"
        + "\"CollPropertyInt32\":[23232323,11223355,10000001],"
        + "\"CollPropertyInt64\":[\"929292929292\",\"333333333333\",\"444444444444\"],"
        + "\"CollPropertySingle\":[1790.0,26600.0,3210.0],"
        + "\"CollPropertyDouble\":[-17900.0,-2.78E7,3210.0],"
        + "\"CollPropertyDecimal\":[\"12\",\"-2\",\"1234\"],"
        + "\"CollPropertyBinary\":[\"q83v\",\"ASNF\",\"VGeJ\"],"
        + "\"CollPropertyDate\":[\"1958-12-03\",\"1999-08-05\",\"2013-06-25\"],"
        + "\"CollPropertyDateTimeOffset\":[\"2015-08-12T03:08:34Z\",\"1970-03-28T12:11:10Z\","
        + "\"1948-02-17T09:09:09Z\"],"
        + "\"CollPropertyDuration\":[\"PT13S\",\"PT5H28M0S\",\"PT1H0S\"],"
        + "\"CollPropertyGuid\":[\"ffffff67-89ab-cdef-0123-456789aaaaaa\",\"eeeeee67-89ab-cdef-0123-456789bbbbbb\","
        + "\"cccccc67-89ab-cdef-0123-456789cccccc\"],"
        + "\"CollPropertyTimeOfDay\":[\"04:14:13\",\"23:59:59\",\"01:12:33\"]"
        + "}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  @Test
  void primitiveCollectionPropertyIEEE754CompatibleInt64() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyInt64");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());

    final String resultString = new String(serializerIEEECompatible
        .primitiveCollection(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("1").navOrPropertyPath(edmProperty.getName()).build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESCollAllPrim(1)/CollPropertyInt64\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[\"929292929292\",\"333333333333\",\"444444444444\"]}",
        resultString);
  }

  @Test
  void primitiveCollectionPropertyIEEE754CompatibleDecimal() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCollAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyDecimal");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());

    final String resultString = new String(serializerIEEECompatible
        .primitiveCollection(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("1").navOrPropertyPath(edmProperty.getName()).build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESCollAllPrim(1)/CollPropertyDecimal\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[\"12\",\"-2\",\"1234\"]}",
        resultString);
  }

  @Test
  void primitivePropertyIEEE754CompatibleInt64() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyInt64");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerIEEECompatible
        .primitive(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName()).build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESAllPrim(32767)/PropertyInt64\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":\"" + Long.MAX_VALUE + "\"}",
        resultString);
  }

  @Test
  void primitivePropertyIEEE754CompatibleDecimal() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyDecimal");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerIEEECompatible
        .primitive(metadata, (EdmPrimitiveType) edmProperty.getType(), property,
            PrimitiveSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName()).build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{"
        + "\"@odata.context\":\"../$metadata#ESAllPrim(32767)/PropertyDecimal\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":\"34\"}",
        resultString);
  }

  @Test
  void entitySetAllPrimIEEE754CompatibleCount() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    EntityCollection entitySet = data.readAll(edmEntitySet);
    entitySet.setCount(entitySet.getEntities().size());
    entitySet.setNext(URI.create("/next"));
    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);
    InputStream result = serializerIEEECompatible.entityCollection(metadata, edmEntitySet.getEntityType(), entitySet,
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .count(countOption)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(resultString, CoreMatchers.startsWith("{"
        + "\"@odata.context\":\"$metadata#ESAllPrim\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.count\":\"4\",\"value\":["));
    MatcherAssert.assertThat(resultString, CoreMatchers.endsWith("],"
        + "\"@odata.nextLink\":\"/next\"}"));

    int count = 0;
    int index = -1;
    while ((index = resultString.indexOf("PropertyInt16\":", ++index)) > 0) {
      count++;
    }
    Assertions.assertEquals(4, count);
  }

  @Test
  void entitySetAllPrimReferenceIEEE754CompatibleCount() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    EntityCollection entitySet = data.readAll(edmEntitySet);
    entitySet.setCount(entitySet.getEntities().size());
    entitySet.setNext(URI.create("/next"));
    CountOption countOption = Mockito.mock(CountOption.class);
    Mockito.when(countOption.getValue()).thenReturn(true);
    InputStream result = serializerIEEECompatible.referenceCollection(metadata, edmEntitySet, entitySet,
        ReferenceCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().asCollection().suffix(Suffix.REFERENCE).build())
            .count(countOption)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);

    MatcherAssert.assertThat(resultString, CoreMatchers.startsWith("{"
        + "\"@odata.context\":\"../$metadata#Collection($ref)\","
        + "\"@odata.count\":\"4\",\"value\":["));
    MatcherAssert.assertThat(resultString, CoreMatchers.endsWith("],"
        + "\"@odata.nextLink\":\"/next\"}"));

    int count = 0;
    int index = -1;
    while ((index = resultString.indexOf("ESAllPrim(", ++index)) > 0) {
      count++;
    }
    Assertions.assertEquals(4, count);
  }

  @Test
  void geoPoint() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryPoint);
    Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            createPoint(1.5, 4.25)));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"Point\",\"coordinates\":[1.5,4.25]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));

    Point point = new Point(Dimension.GEOMETRY, null);
    point.setZ(42);
    entity = new Entity().addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
        point));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"Point\",\"coordinates\":[0.0,0.0,42.0]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  @Test
  void geoMultiPoint() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryMultiPoint);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new MultiPoint(Dimension.GEOMETRY, null, List.of(
                createPoint(2.5, 3.125), createPoint(3.5, 4.125), createPoint(4.5, 5.125)))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"MultiPoint\",\"coordinates\":[[2.5,3.125],[3.5,4.125],[4.5,5.125]]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  @Test
  void geoLineString() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryLineString);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new LineString(Dimension.GEOMETRY, null, List.of(
                createPoint(1, 1), createPoint(2, 2), createPoint(3, 3), createPoint(4, 4), createPoint(5, 5)))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"LineString\",\"coordinates\":[[1.0,1.0],[2.0,2.0],[3.0,3.0],[4.0,4.0],[5.0,5.0]]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  @Test
  void geoMultiLineString() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryMultiLineString);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new MultiLineString(Dimension.GEOMETRY, null, List.of(
                new LineString(Dimension.GEOMETRY, null, List.of(
                    createPoint(1, 1), createPoint(2, 2), createPoint(3, 3), createPoint(4, 4), createPoint(5, 5))),
                new LineString(Dimension.GEOMETRY, null, List.of(
                    createPoint(99.5, 101.5), createPoint(150, 151.25)))))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"MultiLineString\",\"coordinates\":["
        + "[[1.0,1.0],[2.0,2.0],[3.0,3.0],[4.0,4.0],[5.0,5.0]],"
        + "[[99.5,101.5],[150.0,151.25]]]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  @Test
  void geoPolygon() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryPolygon);
    Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new Polygon(Dimension.GEOMETRY, null,
                    List.of(new LineString(Dimension.GEOMETRY, null, List.of(
                            createPoint(1, 1), createPoint(1, 2), createPoint(2, 2),
                            createPoint(2, 1), createPoint(1, 1)))),
                new LineString(Dimension.GEOMETRY, null, List.of(
                    createPoint(0, 0), createPoint(3, 0), createPoint(3, 3),
                    createPoint(0, 3), createPoint(0, 0))))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"Polygon\",\"coordinates\":[[[0.0,0.0],[3.0,0.0],[3.0,3.0],[0.0,3.0],[0.0,0.0]],"
        + "[[1.0,1.0],[1.0,2.0],[2.0,2.0],[2.0,1.0],[1.0,1.0]]]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));

    entity = new Entity().addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
        new Polygon(Dimension.GEOMETRY, null, null,
            new LineString(Dimension.GEOMETRY, null, List.of(
                createPoint(10, 10), createPoint(30, 10), createPoint(30, 30), createPoint(10, 30),
                createPoint(10, 10))))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"Polygon\",\"coordinates\":[[[10.0,10.0],[30.0,10.0],[30.0,30.0],[10.0,30.0],[10.0,10.0]]]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  @Test
  void geoMultiPolygon() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryMultiPolygon);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new MultiPolygon(Dimension.GEOMETRY, null, List.of(
                new Polygon(Dimension.GEOMETRY, null,
                        List.of(new LineString(Dimension.GEOMETRY, null, List.of(
                                createPoint(1, 1), createPoint(1, 2), createPoint(2, 2),
                                createPoint(2, 1), createPoint(1, 1)))),
                    new LineString(Dimension.GEOMETRY, null, List.of(
                        createPoint(0, 0), createPoint(3, 0), createPoint(3, 3), createPoint(0, 3),
                        createPoint(0, 0)))),
                new Polygon(Dimension.GEOMETRY, null,
                        List.of(new LineString(Dimension.GEOMETRY, null, List.of(
                                createPoint(10, 10), createPoint(10, 20),
                                createPoint(20, 10), createPoint(10, 10)))),
                    new LineString(Dimension.GEOMETRY, null, List.of(
                        createPoint(0, 0), createPoint(30, 0), createPoint(0, 30), createPoint(0, 0))))))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"MultiPolygon\",\"coordinates\":["
        + "[[[0.0,0.0],[3.0,0.0],[3.0,3.0],[0.0,3.0],[0.0,0.0]],"
        + "[[1.0,1.0],[1.0,2.0],[2.0,2.0],[2.0,1.0],[1.0,1.0]]],"
        + "[[[0.0,0.0],[30.0,0.0],[0.0,30.0],[0.0,0.0]],"
        + "[[10.0,10.0],[10.0,20.0],[20.0,10.0],[10.0,10.0]]]]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  @Test
  void geoCollection() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryCollection);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new GeospatialCollection(Dimension.GEOMETRY, null, List.of(
                createPoint(100, 0),
                new LineString(Dimension.GEOMETRY, null, List.of(createPoint(101, 0), createPoint(102, 1)))))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":{"
        + "\"type\":\"GeometryCollection\",\"geometries\":["
        + "{\"type\":\"Point\",\"coordinates\":[100.0,0.0]},"
        + "{\"type\":\"LineString\",\"coordinates\":[[101.0,0.0],[102.0,1.0]]}]}}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /**
   * [OData-JSON] section 7.1: a geography or geometry value "is represented as a geometry type as
   * defined in [RFC7946]" - a JSON object - and that does not stop being true inside a collection.
   * Before this fix a collection-valued geo property was written as an array of WKT strings.
   */
  @Test
  void geoCollectionValuedProperty() throws Exception {
    final EdmEntityType entityType = mockCollectionEntityType(EdmPrimitiveTypeKind.GeometryPoint);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.COLLECTION_GEOSPATIAL,
            List.of(createPoint(1.5, 4.25), createPoint(2.5, 5.25))));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":["
        + "{\"type\":\"Point\",\"coordinates\":[1.5,4.25]},"
        + "{\"type\":\"Point\",\"coordinates\":[2.5,5.25]}]}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /** An empty geo collection is an empty JSON array, not an error. */
  @Test
  void geoCollectionValuedPropertyEmpty() throws Exception {
    final EdmEntityType entityType = mockCollectionEntityType(EdmPrimitiveTypeKind.GeographyPoint);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.COLLECTION_GEOSPATIAL,
            List.of()));
    Assertions.assertEquals("{\"" + entityType.getPropertyNames().get(0) + "\":[]}",
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /**
   * Deserialize then serialize: what came in as GeoJSON must go back out as GeoJSON, not as the
   * geometry'SRID=0;Point(...)' literal EdmGeometryPoint.valueToString produces. The deserializer
   * has to tag the value ValueType.GEOSPATIAL for the writer to recognise it.
   */
  @Test
  void geoValueSurvivesTheRoundTripAsGeoJson() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryPoint);
    final String payload = "{\"" + entityType.getPropertyNames().get(0)
        + "\":{\"type\":\"Point\",\"coordinates\":[1.25,2.75]}}";
    final Entity entity = odata.createDeserializer(ContentType.JSON, metadata)
        .entity(new ByteArrayInputStream(payload.getBytes(StandardCharsets.UTF_8)), entityType).getEntity();
    Assertions.assertEquals(ValueType.GEOSPATIAL, entity.getProperties().get(0).getValueType());
    Assertions.assertEquals(payload,
        new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  private EdmProperty mockPrimitiveProperty(final String name, final EdmPrimitiveTypeKind type) {
    EdmProperty property = Mockito.mock(EdmProperty.class);
    Mockito.when(property.getName()).thenReturn(name);
    Mockito.when(property.getType()).thenReturn(odata.createPrimitiveTypeInstance(type));
    Mockito.when(property.isPrimitive()).thenReturn(true);
    return property;
  }

  private EdmEntityType mockEntityType(final EdmPrimitiveTypeKind type) {
    final String name = "Property" + type.name();
    EdmProperty property = mockPrimitiveProperty(name, type);
    EdmEntityType entityType = Mockito.mock(EdmEntityType.class);
    Mockito.when(entityType.getPropertyNames()).thenReturn(List.of(name));
    Mockito.when(entityType.getProperty(name)).thenReturn(property);
    Mockito.when(entityType.getStructuralProperty(name)).thenReturn(property);
    Mockito.when(entityType.getFullQualifiedName())
        .thenReturn(new FullQualifiedName("namespace", "entityType"));
    return entityType;
  }

  private EdmEntityType mockCollectionEntityType(final EdmPrimitiveTypeKind type) {
    EdmProperty property = Mockito.mock(EdmProperty.class);
    final String name = "CollProperty" + type.name();
    Mockito.when(property.getName()).thenReturn(name);
    Mockito.when(property.getType()).thenReturn(odata.createPrimitiveTypeInstance(type));
    Mockito.when(property.isPrimitive()).thenReturn(true);
    Mockito.when(property.isCollection()).thenReturn(true);
    EdmEntityType entityType = Mockito.mock(EdmEntityType.class);
    Mockito.when(entityType.getPropertyNames()).thenReturn(List.of(name));
    Mockito.when(entityType.getProperty(name)).thenReturn(property);
    Mockito.when(entityType.getStructuralProperty(name)).thenReturn(property);
    Mockito.when(entityType.getFullQualifiedName())
        .thenReturn(new FullQualifiedName("namespace", "entityType"));
    return entityType;
  }

  /**
   * [OData-JSON] section 6: "An entity is serialized as a JSON object." A structural property can
   * never be entity-typed ([OData-CSDL] section 7.1), so this shape only ever arrives through an
   * action parameter or return value - but when it does, it must be written, not rejected.
   */
  @Test
  void entityTypedValueIsWrittenAsAnObject() throws Exception {
    final EdmEntityType holder = mockEntityTypedPropertyHolder(false);
    final Entity value = new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 42))
        .addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, "Yes"));
    final Entity entity = new Entity()
        .addProperty(new Property(null, holder.getPropertyNames().get(0), ValueType.ENTITY, value));
    Assertions.assertEquals("{\"" + holder.getPropertyNames().get(0) + "\":"
        + "{\"PropertyInt16\":42,\"PropertyString\":\"Yes\"}}",
        new String(serializerNoMetadata.entity(metadata, holder, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /**
   * [OData-JSON] section 13: the array elements are "representation of an entity or a representation
   * of an entity reference".
   */
  @Test
  void entityCollectionTypedValueIsWrittenAsAnArrayOfObjects() throws Exception {
    final EdmEntityType holder = mockEntityTypedPropertyHolder(true);
    final Entity first = new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1))
        .addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, "One"));
    final Entity second = new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 2))
        .addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, "Two"));
    final Entity entity = new Entity().addProperty(new Property(null, holder.getPropertyNames().get(0),
        ValueType.COLLECTION_ENTITY, List.of(first, second)));
    Assertions.assertEquals("{\"" + holder.getPropertyNames().get(0) + "\":"
        + "[{\"PropertyInt16\":1,\"PropertyString\":\"One\"},"
        + "{\"PropertyInt16\":2,\"PropertyString\":\"Two\"}]}",
        new String(serializerNoMetadata.entity(metadata, holder, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /**
   * [OData-JSON] section 14: an entity reference "is serialized as a JSON object that MUST contain
   * the id of the referenced entity ... but no additional properties or control information."
   */
  @Test
  void entityTypedValueCarryingOnlyAnIdIsWrittenByReference() throws Exception {
    final EdmEntityType holder = mockEntityTypedPropertyHolder(false);
    final Entity reference = new Entity();
    reference.setId(URI.create("ESTwoPrim(32767)"));
    final Entity entity = new Entity()
        .addProperty(new Property(null, holder.getPropertyNames().get(0), ValueType.ENTITY, reference));
    Assertions.assertEquals("{\"" + holder.getPropertyNames().get(0) + "\":"
        + "{\"@odata.id\":\"ESTwoPrim(32767)\"}}",
        new String(serializerNoMetadata.entity(metadata, holder, entity, null)
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /**
   * Closed pin: the error survives for a genuinely illegal shape. An entity value on a property
   * whose declared type is not entity-typed must still fail, and the message must name the property.
   */
  @Test
  void entityValueOnANonEntityPropertyStillFails() {
    final EdmEntityType holder = mockEntityType(EdmPrimitiveTypeKind.String);
    final Entity entity = new Entity().addProperty(new Property(null, holder.getPropertyNames().get(0),
        ValueType.ENTITY, new Entity()));
    final SerializerException e = Assertions.assertThrows(SerializerException.class,
        () -> serializerNoMetadata.entity(metadata, holder, entity, null).getContent().readAllBytes());
    Assertions.assertEquals(SerializerException.MessageKeys.INCONSISTENT_PROPERTY_TYPE, e.getMessageKey());
  }

  /**
   * At metadata=full the entity-typed value's type control information belongs *inside* the object
   * ([OData-JSON] section 4.5.3), written by writeEntity from the instance's own type name - never
   * as a sibling "P@odata.type", which would duplicate and could contradict it. Mirrors how a
   * non-collection complex property is handled.
   */
  @Test
  void entityTypedValueAtFullMetadataHasNoSiblingTypeControlInformation() throws Exception {
    final EdmEntityType holder = mockEntityTypedPropertyHolder(false);
    final Entity value = new Entity();
    value.setType("olingo.odata.test1.ETTwoPrim");
    value.addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 42));
    value.addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, "Yes"));
    final Entity entity = new Entity();
    entity.setType("namespace.entityType");
    entity.addProperty(new Property(null, holder.getPropertyNames().get(0), ValueType.ENTITY, value));
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESHolder/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#namespace.entityType\",\"@odata.id\":null,"
        // No "ParameterETTwoPrim@odata.type" sibling here - the type is inside the object below.
        + "\"ParameterETTwoPrim\":{\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\","
        + "\"@odata.id\":null,\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":42,\"PropertyString\":\"Yes\"}}",
        new String(serializerFullMetadata.entity(metadata, holder, entity, fullMetadataOptions())
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  /**
   * The collection arm keeps the sibling "P@odata.type", exactly as writeComplexCollection does:
   * the array itself is not an object and has nowhere else to carry its type.
   */
  @Test
  void entityCollectionTypedValueAtFullMetadataKeepsTheCollectionTypeControlInformation() throws Exception {
    final EdmEntityType holder = mockEntityTypedPropertyHolder(true);
    final Entity first = new Entity();
    first.setType("olingo.odata.test1.ETTwoPrim");
    first.addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1));
    first.addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, "One"));
    final Entity entity = new Entity();
    entity.setType("namespace.entityType");
    entity.addProperty(new Property(null, holder.getPropertyNames().get(0),
        ValueType.COLLECTION_ENTITY, List.of(first)));
    Assertions.assertEquals("{\"@odata.context\":\"$metadata#ESHolder/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#namespace.entityType\",\"@odata.id\":null,"
        + "\"CollParameterETTwoPrim@odata.type\":\"#Collection(olingo.odata.test1.ETTwoPrim)\","
        + "\"CollParameterETTwoPrim\":[{\"@odata.type\":\"#olingo.odata.test1.ETTwoPrim\","
        + "\"@odata.id\":null,\"PropertyInt16@odata.type\":\"#Int16\","
        + "\"PropertyInt16\":1,\"PropertyString\":\"One\"}]}",
        new String(serializerFullMetadata.entity(metadata, holder, entity, fullMetadataOptions())
            .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  private EntitySerializerOptions fullMetadataOptions() {
    return EntitySerializerOptions.with()
        .contextURL(ContextURL.with().entitySetOrSingletonOrType("ESHolder").suffix(Suffix.ENTITY).build())
        .build();
  }

  /**
   * Mocks an entity type with one entity-typed structural property. CSDL forbids that shape
   * ([OData-CSDL] section 7.1), which is exactly why it has to be mocked: the serializer branch under
   * test serves action parameter and return values, whose Property objects look like this.
   */
  private EdmEntityType mockEntityTypedPropertyHolder(final boolean isCollection) {
    final EdmEntityType valueType = Mockito.mock(EdmEntityType.class);
    Mockito.when(valueType.getKind()).thenReturn(EdmTypeKind.ENTITY);
    Mockito.when(valueType.getFullQualifiedName())
        .thenReturn(new FullQualifiedName("olingo.odata.test1", "ETTwoPrim"));
    Mockito.when(valueType.getPropertyNames()).thenReturn(List.of("PropertyInt16", "PropertyString"));
    Mockito.when(valueType.getNavigationPropertyNames()).thenReturn(List.of());
    // The nested mocks must be built before the when(...) call: creating a mock inside an
    // unfinished stubbing is what Mockito reports as UnfinishedStubbing.
    final EdmProperty int16 = mockPrimitiveProperty("PropertyInt16", EdmPrimitiveTypeKind.Int16);
    final EdmProperty string = mockPrimitiveProperty("PropertyString", EdmPrimitiveTypeKind.String);
    // Facet stubs the real ETTwoPrim.PropertyString carries. Both matter: Mockito's default for
    // isUnicode() is false (which makes EdmString reject the value) and its default for the
    // Integer-returning getMaxLength() is 0, not null (which makes EdmString reject anything longer
    // than the empty string). The geo* mocks get away without them because only EdmString checks
    // these two facets.
    Mockito.when(string.isUnicode()).thenReturn(true);
    Mockito.when(string.getMaxLength()).thenReturn(null);
    Mockito.when(string.isNullable()).thenReturn(true);
    Mockito.when(int16.isNullable()).thenReturn(true);
    Mockito.when(valueType.getStructuralProperty("PropertyInt16")).thenReturn(int16);
    Mockito.when(valueType.getStructuralProperty("PropertyString")).thenReturn(string);

    final EdmProperty property = Mockito.mock(EdmProperty.class);
    final String name = isCollection ? "CollParameterETTwoPrim" : "ParameterETTwoPrim";
    Mockito.when(property.getName()).thenReturn(name);
    Mockito.when(property.getType()).thenReturn(valueType);
    Mockito.when(property.isPrimitive()).thenReturn(false);
    Mockito.when(property.isCollection()).thenReturn(isCollection);

    final EdmEntityType holder = Mockito.mock(EdmEntityType.class);
    Mockito.when(holder.getPropertyNames()).thenReturn(List.of(name));
    Mockito.when(holder.getProperty(name)).thenReturn(property);
    Mockito.when(holder.getStructuralProperty(name)).thenReturn(property);
    Mockito.when(holder.getFullQualifiedName())
        .thenReturn(new FullQualifiedName("namespace", "entityType"));
    return holder;
  }

  @Test
  void geoNonstandardSRID() throws Exception {
    final EdmEntityType entityType = mockEntityType(EdmPrimitiveTypeKind.GeometryPoint);
    final Entity entity = new Entity()
        .addProperty(new Property(null, entityType.getPropertyNames().get(0), ValueType.GEOSPATIAL,
            new Point(Dimension.GEOMETRY, SRID.valueOf("42"))));
    Assertions.assertEquals("{\"PropertyGeometryPoint\":{\"type\":\"Point\",\"coordinates\":[0.0,0.0],"
    		+ "\"crs\":{\"type\":\"name\",\"properties\":{\"name\":\"EPSG:42\"}}}}",
            new String(serializerNoMetadata.entity(metadata, entityType, entity, null)
                .getContent().readAllBytes(), StandardCharsets.UTF_8));
  }

  private Point createPoint(final double x, final double y) {
    Point point = new Point(Dimension.GEOMETRY, null);
    point.setX(x);
    point.setY(y);
    return point;
  }

  @Test
  void expandCycle() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESPeople");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    ExpandItem mockExpandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, "friends");
    LevelsExpandOption levels = Mockito.mock(LevelsExpandOption.class);
    Mockito.when(levels.isMax()).thenReturn(Boolean.TRUE);
    Mockito.when(mockExpandItem.getLevelsOption()).thenReturn(levels);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(mockExpandItem));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{" + 
         "\"@odata.context\":\"$metadata#ESPeople/$entity\"," + 
         "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\"," + 
         "\"id\":1," + 
         "\"name\":\"B\"," + 
         "\"friends\":[" + 
               "{" + 
                  "\"id\":0," + 
                  "\"name\":\"A\"," + 
                  "\"friends\":[" + 
                     "{" + 
                        "\"@odata.id\":\"ESPeople(1)\"" + 
                     "}," + 
                     "{" + 
                        "\"id\":2," + 
                        "\"name\":\"C\"," + 
                        "\"friends\":[" + 
                           "{" + 
                              "\"@odata.id\":\"ESPeople(0)\"" + 
                           "}," + 
                           "{" + 
                              "\"id\":3," + 
                              "\"name\":\"D\"," + 
                              "\"friends\":[" + 
                              "]" + 
                           "}" + 
                        "]" + 
                     "}" + 
                  "]" + 
               "}," + 
               "{" + 
                  "\"id\":2," + 
                  "\"name\":\"C\"," + 
                  "\"friends\":[" + 
                     "{" + 
                        "\"id\":0," + 
                        "\"name\":\"A\"," + 
                        "\"friends\":[" + 
                           "{" + 
                              "\"@odata.id\":\"ESPeople(1)\"" + 
                           "}," + 
                           "{" + 
                              "\"@odata.id\":\"ESPeople(2)\"" + 
                           "}" + 
                        "]" + 
                     "}," + 
                     "{" + 
                        "\"id\":3," + 
                        "\"name\":\"D\"," + 
                        "\"friends\":[" + 
                        "]" + 
                     "}" + 
                  "]" + 
               "}" + 
            "]" + 
         "}";
    Assertions.assertEquals(expected, resultString);
  }

  @Test
  void expandCycleWith3Level() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESPeople");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    ExpandItem mockExpandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, "friends");
    LevelsExpandOption levels = Mockito.mock(LevelsExpandOption.class);
    Mockito.when(levels.isMax()).thenReturn(Boolean.FALSE);
    Mockito.when(levels.getValue()).thenReturn(3);
    Mockito.when(mockExpandItem.getLevelsOption()).thenReturn(levels);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(mockExpandItem));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build())
        .getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{" +
       "\"@odata.context\":\"$metadata#ESPeople/$entity\"," + 
       "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\"," + 
       "\"id\":1," + 
       "\"name\":\"B\"," + 
       "\"friends\":[" + 
         "{" + 
           "\"id\":0," + 
           "\"name\":\"A\"," + 
           "\"friends\":[" + 
             "{" + 
               "\"@odata.id\":\"ESPeople(1)\"" + 
             "}," + 
             "{" + 
               "\"id\":2," + 
               "\"name\":\"C\"," + 
               "\"friends\":[" + 
                 "{" + 
                   "\"@odata.id\":\"ESPeople(0)\"" + 
                 "}," + 
                 "{" + 
                   "\"id\":3," + 
                   "\"name\":\"D\"" + 
                 "}" + 
               "]" + 
             "}" + 
           "]" + 
         "}," + 
         "{" + 
           "\"id\":2," + 
           "\"name\":\"C\"," + 
           "\"friends\":[" + 
             "{" + 
               "\"id\":0," + 
               "\"name\":\"A\"," + 
               "\"friends\":[" + 
                 "{" + 
                   "\"@odata.id\":\"ESPeople(1)\"" + 
                 "}," + 
                 "{" + 
                   "\"@odata.id\":\"ESPeople(2)\"" + 
                 "}" + 
               "]" + 
             "}," + 
             "{" + 
               "\"id\":3," + 
               "\"name\":\"D\"," + 
               "\"friends\":[" + 
               "]" + 
             "}" + 
           "]" + 
         "}" + 
       "]" + 
       "}"; 
    Assertions.assertEquals(expected, resultString);
  }
  
  @Test
  void deriveComplexProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMixPrimCollComp");
    EdmComplexType derivedComplexType = mockComplexType();
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("PropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty("PropertyComp");

    final String resultString = new String(serializer
        .complex(metadata, derivedComplexType, property,
            ComplexSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("32767").navOrPropertyPath(edmProperty.getName() 
                        + "/olingo.odata.test1.CTBase")
                    .build())
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"../../$metadata#ESMixPrimCollComp(32767)/"
        + "PropertyComp/olingo.odata.test1.CTBase\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#olingo.odata.test1.CTBase\","
        + "\"AdditionalPropertyString\":null,"
        + "\"PropertyInt16\":111,"
        + "\"PropertyString\":\"TEST A\"}",
        resultString);
  }

  private EdmComplexType mockComplexType() {
    EdmProperty property1 = Mockito.mock(EdmProperty.class);
    final String name1 = "AdditionalPropertyString";
    Mockito.when(property1.getName()).thenReturn(name1);
    Mockito.when(property1.isNullable()).thenReturn(true);
    Mockito.when(property1.getType()).thenReturn(odata.createPrimitiveTypeInstance(EdmPrimitiveTypeKind.String));
    Mockito.when(property1.isPrimitive()).thenReturn(true);
    
    EdmProperty property2 = Mockito.mock(EdmProperty.class);
    final String name2 = "PropertyInt16";
    Mockito.when(property2.getName()).thenReturn(name2);
    Mockito.when(property2.isNullable()).thenReturn(false);
    Mockito.when(property2.getType()).thenReturn(odata.createPrimitiveTypeInstance(EdmPrimitiveTypeKind.Int16));
    Mockito.when(property2.isPrimitive()).thenReturn(true);
    
    EdmProperty property3 = Mockito.mock(EdmProperty.class);
    final String name3 = "PropertyString";
    Mockito.when(property3.getName()).thenReturn(name3);
    Mockito.when(property3.isNullable()).thenReturn(false);
    Mockito.when(property3.getMaxLength()).thenReturn(50);
    Mockito.when(property3.getType()).thenReturn(odata.createPrimitiveTypeInstance(EdmPrimitiveTypeKind.String));
    Mockito.when(property3.isPrimitive()).thenReturn(true);
    
    EdmComplexType complexType = Mockito.mock(EdmComplexType.class);
    Mockito.when(complexType.getPropertyNames()).thenReturn(List.of(name1, name2, name3));
    Mockito.when(complexType.getStructuralProperty(name1)).thenReturn(property1);
    Mockito.when(complexType.getStructuralProperty(name2)).thenReturn(property2);
    Mockito.when(complexType.getStructuralProperty(name3)).thenReturn(property3);
    EdmComplexType baseComplexType = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1.CTTwoPrim"));
    Mockito.when(complexType.getBaseType()).thenReturn(baseComplexType);
    Mockito.when(complexType.getFullQualifiedName()).thenReturn(
        new FullQualifiedName("olingo.odata.test1.CTBase"));
    Mockito.when(complexType.getName()).thenReturn("CTBase");
    Mockito.when(complexType.getNamespace()).thenReturn("olingo.odata.test1");
    return complexType;
  }  
  
  @Test
  void entityESKeyNavContFullMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESKeyNavCont");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    InputStream result = serializerFullMetadata.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{\"@odata.context\":\"$metadata#ESKeyNavCont/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\",\"@odata.type\":"
        + "\"#olingo.odata.test1.ETKeyNavCont\",\"@odata.id\":\"ESKeyNavCont(32766)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":32766,"
        + "\"PropertyString\":\"Test String1\",\"PropertyCompNavCont\":"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTNavCont\"},"
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":\"ESKeyNavCont(32766)/NavPropertyETTwoKeyNavOne\","
        + "\"NavPropertyETTwoKeyNavMany@odata.navigationLink\":\"ESKeyNavCont(32766)/NavPropertyETTwoKeyNavMany\","
        + "\"NavPropertyETTwoKeyNavContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(32766)/NavPropertyETTwoKeyNavContOne\","
        + "\"NavPropertyETTwoKeyNavContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(32766)/NavPropertyETTwoKeyNavContMany\","
        + "\"NavPropertyETContOne@odata.navigationLink\":\"ESKeyNavCont(32766)/NavPropertyETContOne\","
        + "\"NavPropertyETContMany@odata.navigationLink\":\"ESKeyNavCont(32766)/NavPropertyETContMany\","
        + "\"NavPropertyETBaseContMany@odata.navigationLink\":\"ESKeyNavCont(32766)/NavPropertyETBaseContMany\"}";

    Assertions.assertEquals(expected, resultString);
  }
  
  @Test
  void entityESKeyNavContFullMetadataWithContNav() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESKeyNavCont");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    Link link = entity.getNavigationLink("NavPropertyETContMany");
    InputStream result = serializerFullMetadata.entityCollection(metadata, 
        edmEntitySet.getEntityType().getNavigationProperty("NavPropertyETContMany").getType(), 
        link.getInlineEntitySet(),
        EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().
                type(edmEntitySet.getEntityType().getNavigationProperty("NavPropertyETContMany").getType())
                .entitySetOrSingletonOrType("ESKeyNavCont(-365)/NavPropertyETContMany").build())
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expected = "{\"@odata.context\":\"$metadata#ESKeyNavCont%28-365%29%2FNavPropertyETContMany\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\",\"value\":[{"
        + "\"@odata.type\":\"#olingo.odata.test1.ETCont\",\"@odata.id\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":-32768,"
        + "\"PropertyString\":\"Second Resource - negative values\",\"PropertyInt32@odata.type\":"
        + "\"#Int32\",\"PropertyInt32\":-2147483648,\"PropertyInt64@odata.type\":\"#Int64\","
        + "\"PropertyInt64\":-9223372036854775808,\"PropertySingle@odata.type\":\"#Single\","
        + "\"PropertySingle\":-1.79E8,\"PropertyDouble\":-179000.0,"
        + "\"PropertyDecimal@odata.type\":\"#Decimal\",\"PropertyDecimal\":-34,"
        + "\"PropertyBinary@odata.type\":\"#Binary\",\"PropertyBinary\":\"ASNFZ4mrze8=\","
        + "\"PropertyDate@odata.type\":\"#Date\",\"PropertyDate\":\"2015-11-05\","
        + "\"PropertyDateTimeOffset@odata.type\":\"#DateTimeOffset\","
        + "\"PropertyDateTimeOffset\":\"2005-12-03T07:17:08Z\","
        + "\"PropertyDuration@odata.type\":\"#Duration\","
        + "\"PropertyDuration\":\"PT9S\",\"PropertyGuid@odata.type\":"
        + "\"#Guid\",\"PropertyGuid\":\"76543201-23ab-cdef-0123-456789dddfff\","
        + "\"PropertyTimeOfDay@odata.type\":\"#TimeOfDay\","
        + "\"PropertyTimeOfDay\":\"23:49:14\",\"PropertyBoolean\":false,"
        + "\"PropertyByte@odata.type\":\"#Byte\",\"PropertyByte\":0,"
        + "\"PropertySByte@odata.type\":\"#SByte\",\"PropertySByte\":-128,"
        + "\"NavPropertyETBaseContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)/NavPropertyETBaseContOne\","
        + "\"NavPropertyETBaseContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)/NavPropertyETBaseContMany\","
        + "\"NavPropertyETBaseContTwoContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)/NavPropertyETBaseContTwoContMany\","
        + "\"NavPropertyETBaseContTwoContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)/NavPropertyETBaseContTwoContOne\","
        + "\"NavPropertyETContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)/NavPropertyETContOne\","
        + "\"NavPropertyETContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(-32768)/NavPropertyETContMany\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.ETCont\","
        + "\"@odata.id\":\"ESKeyNavCont(-365)/NavPropertyETContMany(0)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":0,"
        + "\"PropertyString\":\"\",\"PropertyInt32@odata.type\":\"#Int32\","
        + "\"PropertyInt32\":0,\"PropertyInt64@odata.type\":\"#Int64\","
        + "\"PropertyInt64\":0,\"PropertySingle@odata.type\":\"#Single\","
        + "\"PropertySingle\":0.0,\"PropertyDouble\":0.0,"
        + "\"PropertyDecimal@odata.type\":\"#Decimal\",\"PropertyDecimal\":0,"
        + "\"PropertyBinary@odata.type\":\"#Binary\",\"PropertyBinary\":\"\","
        + "\"PropertyDate@odata.type\":\"#Date\",\"PropertyDate\":\"1970-01-01\","
        + "\"PropertyDateTimeOffset@odata.type\":\"#DateTimeOffset\","
        + "\"PropertyDateTimeOffset\":\"2005-12-03T00:00:00Z\","
        + "\"PropertyDuration@odata.type\":\"#Duration\",\"PropertyDuration\":\"PT0S\","
        + "\"PropertyGuid@odata.type\":\"#Guid\","
        + "\"PropertyGuid\":\"76543201-23ab-cdef-0123-456789cccddd\","
        + "\"PropertyTimeOfDay@odata.type\":\"#TimeOfDay\","
        + "\"PropertyTimeOfDay\":\"00:01:01\",\"PropertyBoolean\":false,"
        + "\"PropertyByte@odata.type\":\"#Byte\",\"PropertyByte\":0,"
        + "\"PropertySByte@odata.type\":\"#SByte\",\"PropertySByte\":0,"
        + "\"NavPropertyETBaseContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(0)/NavPropertyETBaseContOne\","
        + "\"NavPropertyETBaseContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(0)/NavPropertyETBaseContMany\","
        + "\"NavPropertyETBaseContTwoContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(0)/NavPropertyETBaseContTwoContMany\","
        + "\"NavPropertyETBaseContTwoContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(0)/NavPropertyETBaseContTwoContOne\","
        + "\"NavPropertyETContOne@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(0)/NavPropertyETContOne\","
        + "\"NavPropertyETContMany@odata.navigationLink\":"
        + "\"ESKeyNavCont(-365)/NavPropertyETContMany(0)/NavPropertyETContMany\"}]}";

    Assertions.assertEquals(expected, resultString);
  }
  
  @Test
  void complexCollectionWithSelectProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESKeyNav");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final EdmComplexType complexType = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1", "CTPrimComp"));
    final EdmProperty propertyWithinCT = (EdmProperty) complexType.getProperty("PropertyInt16"); 
    
    final UriInfoResource resource = ExpandSelectMock.mockComplexTypeResource(propertyWithinCT);
    final SelectItem selectItem = ExpandSelectMock.mockSelectItemForColComplexProperty(resource);
    final SelectOption selectOption = ExpandSelectMock.mockSelectOption(List.of(selectItem));
    
    final String resultString = new String(serializer
        .complexCollection(metadata, (EdmComplexType) edmProperty.getType(), property,
            ComplexSerializerOptions.with()
                .contextURL(ContextURL.with()
                    .entitySet(edmEntitySet).keyPath("1")
                    .navOrPropertyPath("CollPropertyComp")
                    .build()).select(selectOption)
                .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"../$metadata#ESKeyNav(1)/CollPropertyComp\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"value\":[{\"PropertyInt16\":1},{\"PropertyInt16\":2},{\"PropertyInt16\":3}]}",
        resultString);
  }

  @Test
  void complexCollectionPropertyWithSelectNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESKeyNav");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    
    final EdmComplexType complexType = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1", "CTPrimComp"));
    final EdmProperty propertyWithinCT = (EdmProperty) complexType.getProperty("PropertyInt16"); 
    
    final UriInfoResource resource = ExpandSelectMock.mockComplexTypeResource(propertyWithinCT);
    final SelectItem selectItem = ExpandSelectMock.mockSelectItemForColComplexProperty(resource);
    final SelectOption selectOption = ExpandSelectMock.mockSelectOption(List.of(selectItem));
    
    final String resultString = new String(serializerNoMetadata
        .complexCollection(metadata, (EdmComplexType) edmProperty.getType(), property, ComplexSerializerOptions.with()
            .contextURL(ContextURL.with()
                .entitySet(edmEntitySet).keyPath("1")
                .navOrPropertyPath("CollPropertyComp")
                .build()).select(selectOption).build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"value\":[{\"PropertyInt16\":1},{\"PropertyInt16\":2},{\"PropertyInt16\":3}]}",
        resultString);
  }

  @Test
  void complexCollectionPropertyWithSelectWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESKeyNav");
    final EdmProperty edmProperty = (EdmProperty) edmEntitySet.getEntityType().getProperty("CollPropertyComp");
    
    final EdmComplexType complexType = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1", "CTPrimComp"));
    final EdmProperty propertyWithinCT = (EdmProperty) complexType.getProperty("PropertyInt16"); 
    
    final UriInfoResource resource = ExpandSelectMock.mockComplexTypeResource(propertyWithinCT);
    final SelectItem selectItem = ExpandSelectMock.mockSelectItemForColComplexProperty(resource);
    final SelectOption selectOption = ExpandSelectMock.mockSelectOption(List.of(selectItem));
    
    final Property property = data.readAll(edmEntitySet).getEntities().get(0).getProperty(edmProperty.getName());
    final String resultString = new String(serializerFullMetadata
            .complexCollection(metadata, (EdmComplexType) edmProperty.getType(),
                property, ComplexSerializerOptions.with()
                    .contextURL(ContextURL.with().entitySet(edmEntitySet)
                        .keyPath("1")
                        .navOrPropertyPath("CollPropertyComp").build())
                    .select(selectOption)
                    .build())
            .getContent().readAllBytes(), StandardCharsets.UTF_8);
    assertTrue(resultString.contains("\"value\":[{\"@odata.type\":\"#olingo.odata.test1.CTPrimComp\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":1},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTPrimComp\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":2},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTPrimComp\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":3}]"));
  }
  
  @Test
  void selectNavigationProperty() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoKeyNav");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final SelectItem selectItem = ExpandSelectMock.mockSelectItem(edmEntitySet, 
        "CollPropertyCompNav", "NavPropertyETTwoKeyNavOne");
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(selectItem));
    InputStream result = serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .select(select)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESTwoKeyNav/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.id\":\"ESTwoKeyNav(PropertyInt16=1,PropertyString='1')\","
        + "\"PropertyInt16\":1,\"PropertyString\":\"1\",\"CollPropertyCompNav\":[{}]}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void entityWithExtendedComplexTypeWithMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompMixPrimCollComp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);
    final String resultString = new String(serializerFullMetadata
        .entity(metadata, edmEntitySet.getEntityType(), entity, 
            EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@odata.context\":\"$metadata#ESCompMixPrimCollComp/$entity\","
        + "\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#olingo.odata.test1.ETCompMixPrimCollComp\","
        + "\"@odata.id\":\"ESCompMixPrimCollComp(1)\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":1,"
        + "\"PropertyMixedPrimCollComp\":"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTMixPrimCollComp\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":1,"
        + "\"CollPropertyString@odata.type\":\"#Collection(String)\","
        + "\"CollPropertyString\":[\"Employee1@company.example\","
        + "\"Employee2@company.example\",\"Employee3@company.example\"],"
        + "\"PropertyComp\":{\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":333,"
        + "\"PropertyString\":\"TEST123\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":"
        + "\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\","
        + "\"NavPropertyETMediaOne@odata.navigationLink\":\"ESMedia(2)\"},"
        + "\"CollPropertyComp@odata.type\":\"#Collection(olingo.odata.test1.CTTwoPrim)\","
        + "\"CollPropertyComp\":[{\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":222,"
        + "\"PropertyString\":\"TEST9876\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\"},"
        + "{\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":333,"
        + "\"PropertyString\":\"TEST123\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\"}],"
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":"
        + "\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\","
        + "\"NavPropertyETTwoKeyNavMany@odata.navigationLink\":"
        + "\"ESCompMixPrimCollComp(1)/PropertyMixedPrimCollComp/NavPropertyETTwoKeyNavMany\"}}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void extendedcomplexPropertyWithNavWithMetadataFull() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompMixPrimCollComp");
    final EdmProperty edmComplexType = (EdmProperty) edmEntitySet.getEntityType().
        getProperty("PropertyMixedPrimCollComp");
    
    final EdmComplexType complexType = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1", "CTMixPrimCollComp"));
    
    EdmProperty edmProperty = (EdmProperty) complexType.getProperty("PropertyComp");
    final ComplexValue complexValue = data.readAll(edmEntitySet).getEntities().get(0).
        getProperty("PropertyMixedPrimCollComp").asComplex();
    final Property property = complexValue.getValue().get(2);
    final String resultString = new String(serializerFullMetadata
             .complex(metadata, (EdmComplexType) edmProperty.getType(), property,
                    ComplexSerializerOptions.with()
                            .contextURL(ContextURL.with()
                                    .entitySet(edmEntitySet).keyPath("1")
                                    .navOrPropertyPath(edmComplexType.getName()+"/"+property.getName())
                                        .build()).build()).getContent().readAllBytes(), StandardCharsets.UTF_8);
    Assertions.assertEquals("{\"@odata.context\":\"../../$metadata#ESCompMixPrimCollComp(1)/"
        + "PropertyMixedPrimCollComp/PropertyComp\",\"@odata.metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@odata.type\":\"#olingo.odata.test1.CTTwoPrim\","
        + "\"PropertyInt16@odata.type\":\"#Int16\",\"PropertyInt16\":333,"
        + "\"PropertyString\":\"TEST123\","
        + "\"NavPropertyETTwoKeyNavOne@odata.navigationLink\":"
        + "\"ESTwoKeyNav(PropertyInt16=1,PropertyString='2')\","
        + "\"NavPropertyETMediaOne@odata.navigationLink\":\"ESMedia(2)\"}",resultString);
  }
  
  @Test
  void expandStreamPropertyOnComplex() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESStreamOnComplexProp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    final ExpandItem expandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, 
        "PropertyCompWithStream", "PropertyStream");
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(List.of(expandItem));
    InputStream result = serializerV401.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    // [OData-JSON] 4.5.12/3.1.1: the entity-level stream link is not the computed
    // "ESStreamOnComplexProp(7)/PropertyEntityStream", and nothing is computable at all for a stream
    // property nested in a complex value, so both links are written at metadata=minimal.
    final String expectedResult = "{\"@context\":\"$metadata#ESStreamOnComplexProp/$entity\","
        + "\"@metadataEtag\":\"W/\\\"metadataETag\\\"\",\"PropertyInt16\":7,"
            + "\"PropertyInt32\":10,\"PropertyEntityStream@mediaEtag\":\"eTag\","
            + "\"PropertyEntityStream@mediaContentType\":\"image/jpeg\","
            + "\"PropertyEntityStream@mediaEditLink\":\"http://mediaserver:1234/editLink\","
            + "\"PropertyCompWithStream\":{\"PropertyStream@mediaEtag\":\"eTag\","
            + "\"PropertyStream@mediaContentType\":\"image/jpeg\","
            + "\"PropertyStream@mediaEditLink\":\"http://mediaserver:1234/editLink\",\"PropertyStream\":"
            + "\"\ufffdioz\ufffd\\\"\ufffd\",\"PropertyComp\":{\"PropertyInt16\":333,"
                + "\"PropertyString\":\"TEST123\"}}}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void expandStreamPropertyOnComplexWithFullMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESStreamOnComplexProp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    final ExpandItem expandItem1 = ExpandSelectMock.mockExpandItem(edmEntitySet, 
        "PropertyCompWithStream", "PropertyStream");
    final ExpandItem expandItem2 = ExpandSelectMock.mockExpandItem(edmEntitySet, 
        "PropertyEntityStream");
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(List.of(expandItem1, expandItem2));
    InputStream result = serializerFullMetadataV401.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"@context\":\"$metadata#ESStreamOnComplexProp/$entity\","
        + "\"@metadataEtag\":\"W/\\\"metadataETag\\\"\","
        + "\"@type\":\"#olingo.odata.test1.ETStreamOnComplexProp\","
        + "\"@id\":\"ESStreamOnComplexProp(7)\",\"PropertyInt16@type\":\"#Int16\","
        + "\"PropertyInt16\":7,\"PropertyInt32@type\":\"#Int32\",\"PropertyInt32\":10,"
        + "\"PropertyEntityStream@type\":\"#Stream\",\"PropertyEntityStream@mediaEtag\":\"eTag\","
        + "\"PropertyEntityStream@mediaContentType\":\"image/jpeg\","
        + "\"PropertyEntityStream@mediaEditLink\":\"http://mediaserver:1234/editLink\","
        + "\"PropertyEntityStream\":\"\ufffdioz\ufffd\\\"\ufffd\","
            + "\"PropertyCompWithStream\":{\"@type\":\"#olingo.odata.test1.CTWithStreamProp\","
            + "\"PropertyStream@type\":\"#Stream\",\"PropertyStream@mediaEtag\":\"eTag\","
            + "\"PropertyStream@mediaContentType\":\"image/jpeg\","
            + "\"PropertyStream@mediaEditLink\":\"http://mediaserver:1234/editLink\","
            + "\"PropertyStream\":\"\ufffdioz\ufffd\\\"\ufffd\",\"PropertyComp\":"
                + "{\"@type\":\"#olingo.odata.test1.CTTwoPrim\",\"PropertyInt16@type\":\"#Int16\","
                + "\"PropertyInt16\":333,\"PropertyString\":\"TEST123\"},"
                + "\"NavPropertyETStreamOnComplexPropOne@navigationLink\":\"ESWithStream(7)\","
                + "\"NavPropertyETStreamOnComplexPropMany@navigationLink\":"
                + "\"ESStreamOnComplexProp(7)/PropertyCompWithStream/NavPropertyETStreamOnComplexPropMany\"}}";
    Assertions.assertEquals(expectedResult, resultString);
  }
  
  @Test
  void expandStreamPropertyOnComplexWithNoMetadata() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESStreamOnComplexProp");
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(1);
    final ExpandItem expandItem = ExpandSelectMock.mockExpandItem(edmEntitySet, 
        "PropertyCompWithStream", "PropertyStream");
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(List.of(expandItem));
    InputStream result = serializerNoMetadataV401.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);
    final String expectedResult = "{\"PropertyInt16\":7,\"PropertyInt32\":10,"
        + "\"PropertyCompWithStream\":{\"PropertyStream\":\"\ufffdioz\ufffd\\\"\ufffd\","
            + "\"PropertyComp\":{\"PropertyInt16\":333,\"PropertyString\":\"TEST123\"}}}";
    Assertions.assertEquals(expectedResult, resultString);
  }

  // OLINGO-1307: $expand on nav property of complex type must include the complex property
  // even when $select does not mention it.
  @Test
  void expandNavOnComplexWithSelectExcludingComplex() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESCompMixPrimCollComp");
    final EdmEntityType entityType = edmEntitySet.getEntityType();
    final Entity entity = data.readAll(edmEntitySet).getEntities().get(0);

    // Build $expand=PropertyMixedPrimCollComp/NavPropertyETTwoKeyNavOne
    // Must use UriResourceComplexProperty (not UriResourceProperty) for getExpandedItemsPath() to work
    final EdmProperty complexProp = (EdmProperty) entityType.getProperty("PropertyMixedPrimCollComp");
    final EdmStructuredType complexType = (EdmStructuredType) complexProp.getType();
    final UriResourceComplexProperty complexResource = Mockito.mock(UriResourceComplexProperty.class);
    Mockito.when(complexResource.getProperty()).thenReturn(complexProp);
    Mockito.when(complexResource.getSegmentValue()).thenReturn(complexProp.getName());
    Mockito.when(complexResource.getType()).thenReturn(complexType);
    final EdmNavigationProperty navProp = complexType.getNavigationProperty("NavPropertyETTwoKeyNavOne");
    final UriResourceNavigation navResource = Mockito.mock(UriResourceNavigation.class);
    Mockito.when(navResource.getProperty()).thenReturn(navProp);
    Mockito.when(navResource.getSegmentValue()).thenReturn(navProp.getName());
    Mockito.when(navResource.getType()).thenReturn(navProp.getType());

    final UriInfoResource expandPath = Mockito.mock(UriInfoResource.class);
    Mockito.when(expandPath.getUriResourceParts()).thenReturn(List.of(complexResource, navResource));

    final ExpandItem expandItem = Mockito.mock(ExpandItem.class);
    Mockito.when(expandItem.getResourcePath()).thenReturn(expandPath);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(List.of(expandItem));

    // $select=PropertyInt16 (does NOT include PropertyMixedPrimCollComp)
    final SelectOption select = ExpandSelectMock.mockSelectOption(List.of(
        ExpandSelectMock.mockSelectItem(edmEntitySet, "PropertyInt16")));

    InputStream result = serializer.entity(metadata, entityType, entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build())
            .expand(expand)
            .select(select)
            .build()).getContent();
    final String resultString = new String(result.readAllBytes(), StandardCharsets.UTF_8);

    // PropertyMixedPrimCollComp must be present (implicitly selected by $expand)
    assertTrue(resultString.contains("\"PropertyMixedPrimCollComp\""),
        "Complex property referenced by $expand must be included even when not in $select");
    // The expanded nav property must be inlined
    assertTrue(resultString.contains("\"NavPropertyETTwoKeyNavOne\""),
        "Expanded navigation property within complex type must be present");
    // PropertyInt16 should be in the output ($select)
    assertTrue(resultString.contains("\"PropertyInt16\""));
  }
}
