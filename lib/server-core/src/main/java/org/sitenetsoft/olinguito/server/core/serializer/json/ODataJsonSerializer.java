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
 * Copyright 2026 SiteNetSoft - Replaced Apache Commons with Java standard library
 * Copyright 2026 SiteNetSoft - Modernized Collections usage
 * Copyright 2026 SiteNetSoft - Replaced O(N²) property lookup with HashMap (OLINGO-1625)
 * Copyright 2026 SiteNetSoft - Fixed $expand=* including stream properties,
 * instance annotations on single properties, $expand with $level nested
 * navigation, transient entity id handling including onlyReference null safety (OLINGO-1612/1611/1608/1594)
 * Copyright 2026 SiteNetSoft - OLINGO-1550: Skip aggregated-away key properties in $apply=groupby
 * Copyright 2026 SiteNetSoft - OLINGO-1019: Synthesize nav links in JSON metadata=full
 * Copyright 2026 SiteNetSoft - OLINGO-1307: Include expanded complex properties even when not in $select
 * Copyright 2026 SiteNetSoft - Add OpenType support (serialize dynamic properties in JSON)
 * Copyright 2026 SiteNetSoft - Added the omit-values preference (OData 4.01, Protocol Section 8.2.8.6)
 * Copyright 2026 SiteNetSoft - Write collection-valued geospatial properties as GeoJSON objects
 * Copyright 2026 SiteNetSoft - OLINGO-1588: Serialize entity-typed and entity-collection values,
 * including the @id-only by-reference form
 * Copyright 2026 SiteNetSoft - Stream primitive and complex collection-valued properties straight
 * onto the response channel instead of buffering them
 * Copyright 2026 SiteNetSoft - OLINGO-1505: Write stream-property media links whenever they are not
 * the computed ones, not only at metadata=full
 * Copyright 2026 SiteNetSoft - Tier 8 Wave 3: inline count for a counted collection property
 * Copyright 2026 SiteNetSoft - Tier 8 Wave 4: write computed properties, including on closed types
 * Copyright 2026 SiteNetSoft - Review 2026-12-16: NaN/INF as strings, type definitions as their underlying
 * type, expanded entity ids from the binding target, metadata=full type control information, delta link
 * only on the last page, streamed results (computed properties, eager context URL check, generator
 * closed without completing the payload), null and mistyped complex collection items, entity references
 * without etag or media control information
 */
package org.sitenetsoft.olinguito.server.core.serializer.json;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import java.util.Base64;
import org.sitenetsoft.olinguito.commons.api.Constants;
import org.sitenetsoft.olinguito.commons.api.IConstants;
import org.sitenetsoft.olinguito.commons.api.constants.Constantsv00;
import org.sitenetsoft.olinguito.commons.api.data.AbstractEntityCollection;
import org.sitenetsoft.olinguito.commons.api.data.ComplexValue;
import org.sitenetsoft.olinguito.commons.api.data.ContextURL;
import org.sitenetsoft.olinguito.commons.api.data.Entity;
import org.sitenetsoft.olinguito.commons.api.data.EntityCollection;
import org.sitenetsoft.olinguito.commons.api.data.EntityIterator;
import org.sitenetsoft.olinguito.commons.api.data.Link;
import org.sitenetsoft.olinguito.commons.api.data.Linked;
import org.sitenetsoft.olinguito.commons.api.data.Operation;
import org.sitenetsoft.olinguito.commons.api.data.Property;
import org.sitenetsoft.olinguito.commons.api.data.PropertyIterator;
import org.sitenetsoft.olinguito.commons.api.data.ValueType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmBindingTarget;
import org.sitenetsoft.olinguito.commons.api.edm.EdmComplexType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntityContainer;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntitySet;
import org.sitenetsoft.olinguito.commons.api.edm.EdmException;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntityType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmNavigationProperty;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeException;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeKind;
import org.sitenetsoft.olinguito.commons.api.edm.EdmProperty;
import org.sitenetsoft.olinguito.commons.api.edm.EdmStructuredType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmTypeDefinition;
import org.sitenetsoft.olinguito.commons.api.edm.FullQualifiedName;
import org.sitenetsoft.olinguito.commons.api.edm.constants.EdmTypeKind;
import org.sitenetsoft.olinguito.commons.api.edm.geo.ComposedGeospatial;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Geospatial;
import org.sitenetsoft.olinguito.commons.api.edm.geo.GeospatialCollection;
import org.sitenetsoft.olinguito.commons.api.edm.geo.LineString;
import org.sitenetsoft.olinguito.commons.api.edm.geo.MultiLineString;
import org.sitenetsoft.olinguito.commons.api.edm.geo.MultiPoint;
import org.sitenetsoft.olinguito.commons.api.edm.geo.MultiPolygon;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Point;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Polygon;
import org.sitenetsoft.olinguito.commons.api.edm.geo.SRID;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.commons.core.edm.primitivetype.EdmPrimitiveTypeFactory;
import org.sitenetsoft.olinguito.server.api.ODataServerError;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.api.serializer.ComplexSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EntityCollectionSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EntitySerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.PrimitiveSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.ReferenceCollectionSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.ReferenceSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerException;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerResult;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerStreamResult;
import org.sitenetsoft.olinguito.server.api.uri.UriHelper;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.CountOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandItem;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.LevelsExpandOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ComputeOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.apply.ComputeExpression;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.SelectOption;
import org.sitenetsoft.olinguito.server.core.ODataWritableContent;
import org.sitenetsoft.olinguito.server.core.serializer.AbstractODataSerializer;
import org.sitenetsoft.olinguito.server.core.serializer.SerializerResultImpl;
import org.sitenetsoft.olinguito.server.core.serializer.utils.CircleStreamBuffer;
import org.sitenetsoft.olinguito.server.core.serializer.utils.ContentTypeHelper;
import org.sitenetsoft.olinguito.server.core.serializer.utils.ContextURLBuilder;
import org.sitenetsoft.olinguito.server.core.serializer.utils.ExpandSelectHelper;
import org.sitenetsoft.olinguito.server.core.uri.UriHelperImpl;
import org.sitenetsoft.olinguito.server.core.uri.queryoption.ExpandOptionImpl;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;

public class ODataJsonSerializer extends AbstractODataSerializer {

  private static final Map<Geospatial.Type, String> geoValueTypeToJsonName;
  static {
    Map<Geospatial.Type, String> temp = new EnumMap<>(Geospatial.Type.class);
    temp.put(Geospatial.Type.POINT, Constants.ELEM_POINT);
    temp.put(Geospatial.Type.MULTIPOINT, Constants.ELEM_MULTIPOINT);
    temp.put(Geospatial.Type.LINESTRING, Constants.ELEM_LINESTRING);
    temp.put(Geospatial.Type.MULTILINESTRING, "MultiLineString");
    temp.put(Geospatial.Type.POLYGON, Constants.ELEM_POLYGON);
    temp.put(Geospatial.Type.MULTIPOLYGON, "MultiPolygon");
    temp.put(Geospatial.Type.GEOSPATIALCOLLECTION, "GeometryCollection");
    geoValueTypeToJsonName = Collections.unmodifiableMap(temp);
  }

  /**
   * Dynamic-property {@link EdmPrimitiveTypeKind}s whose JSON representation is unambiguous from the
   * wire value alone (a JSON string or a JSON number), so a <code>name@odata.type</code> annotation can
   * be omitted for them under minimal metadata. Mirrors the (smaller) declared-property allow-list in
   * {@link #writePropertyType}, but is intentionally broader: a dynamic property has no EDM-declared
   * type for a client to fall back on, so every numeric kind must be considered self-describing.
   */
  private static final Set<EdmPrimitiveTypeKind> JSON_NATIVE_DYNAMIC_KINDS = Set.of(
      EdmPrimitiveTypeKind.String, EdmPrimitiveTypeKind.Boolean, EdmPrimitiveTypeKind.Int16,
      EdmPrimitiveTypeKind.Int32, EdmPrimitiveTypeKind.Int64, EdmPrimitiveTypeKind.Double,
      EdmPrimitiveTypeKind.Decimal, EdmPrimitiveTypeKind.Single);

  private final boolean isIEEE754Compatible;
  private final boolean isODataMetadataNone;
  private final boolean isODataMetadataFull;
  /**
   * Names of the properties a $compute option produced for this response. They are dynamic
   * properties, so they must be written even when the entity's type is closed
   * ([OData-Protocol] 11.2.5.3). Set per serialization; a serializer instance serves one response.
   */
  private Set<String> computedPropertyNames = Collections.emptySet();
  private IConstants constants;
  private ODataJsonInstanceAnnotationSerializer instanceAnnotSerializer;

  /**
   * Whether null-valued, non-annotated properties are omitted from the current top-level
   * {@link #entity} / {@link #entityCollection} call, per the <code>omit-values=nulls</code>
   * preference ([OData-Protocol] Section 8.2.8.6). Set at the start of each top-level entry point
   * from that call's {@link EntitySerializerOptions#isOmitNulls()} /
   * {@link EntityCollectionSerializerOptions#isOmitNulls()}, and read (only, never mutated) by
   * {@link #writeProperty} for the whole synchronous recursive write, including nested complex
   * values. Safe as instance state because {@link org.sitenetsoft.olinguito.server.core.ODataImpl}
   * creates a fresh {@code ODataJsonSerializer} per {@code createSerializer} call and each top-level
   * write runs to completion synchronously before the next one is issued on the same instance.
   *
   * <p><b>Invariant (entry-point-scoped field):</b> this field is shared by every public entry
   * point that can reach {@link #writeProperty} / {@link #writeComplexValue} — currently
   * {@link #entity}, {@link #entityCollection}, {@link #entityCollectionIntoStream} (which sets it
   * from the option carried by their respective serializer-options types), and {@link #primitive},
   * {@link #primitiveCollection}, {@link #complex}, {@link #complexCollection} (whose options types
   * have no omit-values option, so they explicitly reset it to {@code false} at entry). Every public
   * entry point that reaches the shared write chain MUST either set this field from its own option or
   * reset it to {@code false}; otherwise a value left over from a prior call on the same instance
   * could leak into a call whose options type does not support (and so cannot disable) the
   * preference. Adding a new entry point that reaches {@link #writeProperty} requires doing one of
   * the two.
   */
  private boolean omitNulls;

  public ODataJsonSerializer(final ContentType contentType, final IConstants constants) {
    isIEEE754Compatible = ContentTypeHelper.isODataIEEE754Compatible(contentType);
    isODataMetadataNone = ContentTypeHelper.isODataMetadataNone(contentType);
    isODataMetadataFull = ContentTypeHelper.isODataMetadataFull(contentType);
    this.constants = constants;
    instanceAnnotSerializer = new ODataJsonInstanceAnnotationSerializer(contentType, constants);
  }

  public ODataJsonSerializer(final ContentType contentType) {
    isIEEE754Compatible = ContentTypeHelper.isODataIEEE754Compatible(contentType);
    isODataMetadataNone = ContentTypeHelper.isODataMetadataNone(contentType);
    isODataMetadataFull = ContentTypeHelper.isODataMetadataFull(contentType);
    this.constants = new Constantsv00();
    instanceAnnotSerializer = new ODataJsonInstanceAnnotationSerializer(contentType, constants);
  }

  @Override
  public SerializerResult serviceDocument(final ServiceMetadata metadata, final String serviceRoot)
      throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;

    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      new ServiceDocumentJsonSerializer(metadata, serviceRoot, isODataMetadataNone).writeServiceDocument(json);

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
    cachedException =
        new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
    throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult metadataDocument(final ServiceMetadata serviceMetadata) throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;

    
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      new MetadataDocumentJsonSerializer(serviceMetadata).writeMetadataDocument(json);
      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult error(final ODataServerError error) throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      new ODataErrorSerializer().writeErrorDocument(json, error);

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult entityCollection(final ServiceMetadata metadata,
      final EdmEntityType entityType, final AbstractEntityCollection entitySet,
      final EntityCollectionSerializerOptions options) throws SerializerException {
    computedPropertyNames = computedPropertyNames(options);
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    boolean pagination = false;
    omitNulls = options != null && options.isOmitNulls();

    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      json.writeStartObject();

      final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
      String name = entityIdBase(metadata, contextURL);
      writeContextURL(contextURL, json);

      writeMetadataETag(metadata, json);

      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", entitySet.getCount(), json);
      }
      writeOperations(entitySet.getOperations(), json);
      json.writeFieldName(Constants.VALUE);
      if (options == null) {
        writeEntitySet(metadata, entityType, entitySet, null, null, null, false, null, name, json);
      } else {
        writeEntitySet(metadata, entityType, entitySet,
            options.getExpand(), null, options.getSelect(), options.getWriteOnlyReferences(), null, name, json);
      }
      pagination = writeNextLink(entitySet, json, pagination);
      writeDeltaLink(entitySet, json, pagination);

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException | IllegalArgumentException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerStreamResult entityCollectionStreamed(ServiceMetadata metadata, EdmEntityType entityType,
      EntityIterator entities, EntityCollectionSerializerOptions options) throws SerializerException {
    // Fail now, while the handler can still turn the exception into an error response; inside
    // ODataContent.write the status line has already been sent.
    checkContextURL(options == null ? null : options.getContextURL());
    return ODataWritableContent.with(entities, entityType, this, metadata, options).build();
  }

  public void entityCollectionIntoStream(final ServiceMetadata metadata,
      final EdmEntityType entityType, final EntityIterator entitySet,
      final EntityCollectionSerializerOptions options, final OutputStream outputStream)
      throws SerializerException {

    SerializerException cachedException;
    boolean pagination = false;
    computedPropertyNames = computedPropertyNames(options);
    omitNulls = options != null && options.isOmitNulls();
    final DiscardableOutputStream target = new DiscardableOutputStream(outputStream);
    JsonGenerator json = null;
    try {
      json = new JsonFactory().createGenerator(target);
      json.writeStartObject();

      final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
      writeContextURL(contextURL, json);

      writeMetadataETag(metadata, json);

      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", entitySet.getCount(), json);
      }
      json.writeFieldName(Constants.VALUE);
      String name = entityIdBase(metadata, contextURL);
      if (options == null) {
        writeEntitySet(metadata, entityType, entitySet, null, null, null, false, null, name, json);
      } else {
        writeEntitySet(metadata, entityType, entitySet,
            options.getExpand(), null, options.getSelect(), options.getWriteOnlyReferences(), null, name, json);
      }
      // next link support for streaming results
      writeNextLink(entitySet, json, pagination);

      json.close();
      json = null;
    } catch (final IOException | IllegalArgumentException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeIncomplete(json, target);
    }
  }

  /**
   * Releases a generator that writes straight onto the response after a failure, without completing
   * the payload: closing a generator normally appends the missing closing brackets and flushes, which
   * would turn a truncated body into well-formed JSON that a client could mistake for the whole
   * result ([OData-Protocol] section 9.4 requires an in-stream error to leave the payload malformed).
   * The bytes still in the generator's buffer are dropped, and the response stream stays open for a
   * registered {@link org.sitenetsoft.olinguito.server.api.ODataContentWriteErrorCallback}.
   */
  private static void closeIncomplete(final JsonGenerator json, final DiscardableOutputStream target) {
    if (json != null) {
      target.discard();
      try {
        json.close();
      } catch (final IOException e) {
        // nothing reaches the response any more; the original failure is being reported
      }
    }
  }

  /** An output stream that can be cut off from its target, so that closing a writer cannot reach it. */
  private static final class DiscardableOutputStream extends FilterOutputStream {
    private boolean discarded;

    DiscardableOutputStream(final OutputStream target) {
      super(target);
    }

    void discard() {
      discarded = true;
    }

    @Override
    public void write(final int b) throws IOException {
      if (!discarded) {
        out.write(b);
      }
    }

    @Override
    public void write(final byte[] b, final int off, final int len) throws IOException {
      if (!discarded) {
        out.write(b, off, len);
      }
    }

    @Override
    public void flush() throws IOException {
      if (!discarded) {
        out.flush();
      }
    }

    @Override
    public void close() throws IOException {
      if (!discarded) {
        out.close();
      }
    }
  }

  @Override
  public SerializerStreamResult primitiveCollectionStreamed(final ServiceMetadata metadata,
      final EdmPrimitiveType type, final PropertyIterator properties,
      final PrimitiveSerializerOptions options) throws SerializerException {
    checkContextURL(options == null ? null : options.getContextURL());
    return ODataWritableContent.with(properties, type, this, metadata, options).build();
  }

  @Override
  public SerializerStreamResult complexCollectionStreamed(final ServiceMetadata metadata,
      final EdmComplexType type, final PropertyIterator properties,
      final ComplexSerializerOptions options) throws SerializerException {
    checkContextURL(options == null ? null : options.getContextURL());
    return ODataWritableContent.with(properties, type, this, metadata, options).build();
  }

  /**
   * Writes a primitive collection straight onto {@code outputStream}, producing byte-for-byte the
   * payload {@link #primitiveCollection} produces for the same data.
   *
   * <p>The member order — context, metadata ETag, type, count, value, next link — is the order
   * [OData-JSON] section 4.4 requires of a streaming payload: the context control information first
   * and the count before the value.</p>
   *
   * <p>Unlike {@link #primitiveCollection}, this writes no {@code operations} and no instance
   * annotations, because a {@link PropertyIterator} carries neither; byte-for-byte parity with the
   * buffered form therefore holds only for data that has neither.</p>
   */
  public void primitiveCollectionIntoStream(final ServiceMetadata metadata, final EdmPrimitiveType type,
      final PropertyIterator properties, final PrimitiveSerializerOptions options,
      final OutputStream outputStream) throws SerializerException {
    // PrimitiveSerializerOptions has no omit-values option; reset the shared omitNulls field so it
    // cannot leak in from a prior entity()/entityCollection() call on this same instance.
    omitNulls = false;
    final DiscardableOutputStream target = new DiscardableOutputStream(outputStream);
    JsonGenerator json = null;
    try {
      json = new JsonFactory().createGenerator(target);
      json.writeStartObject();
      writeContextURL(checkContextURL(options == null ? null : options.getContextURL()), json);
      writeMetadataETag(metadata, json);
      if (isODataMetadataFull) {
        json.writeStringField(constants.getType(), "#Collection(" + type.getFullQualifiedName().getName() + ")");
      }
      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", properties.getCount(), json);
      }
      json.writeFieldName(Constants.VALUE);
      json.writeStartArray();
      while (properties.hasNext()) {
        final Property element = properties.next();
        writePrimitiveCollectionElement(type, properties.getName(), properties.getValueType(),
            element == null ? null : element.getValue(),
            options == null ? null : options.isNullable(),
            options == null ? null : options.getMaxLength(),
            options == null ? null : options.getPrecision(),
            options == null ? null : options.getScale(),
            options == null ? null : options.isUnicode(), json);
      }
      json.writeEndArray();
      if (properties.getNext() != null) {
        json.writeStringField(constants.getNextLink(), properties.getNext().toASCIIString());
      }
      json.writeEndObject();
      json.close();
      json = null;
    } catch (final IOException | IllegalArgumentException e) {
      throw new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
    } finally {
      closeIncomplete(json, target);
    }
  }

  /**
   * Writes a complex collection straight onto {@code outputStream}, producing byte-for-byte the
   * payload {@link #complexCollection} produces for the same data.
   *
   * <p>Unlike {@link #complexCollection}, this writes no {@code operations} and no instance
   * annotations, because a {@link PropertyIterator} carries neither; byte-for-byte parity with the
   * buffered form therefore holds only for data that has neither.</p>
   */
  public void complexCollectionIntoStream(final ServiceMetadata metadata, final EdmComplexType type,
      final PropertyIterator properties, final ComplexSerializerOptions options,
      final OutputStream outputStream) throws SerializerException {
    // ComplexSerializerOptions has no omit-values option; same reset obligation as above.
    omitNulls = false;
    final DiscardableOutputStream target = new DiscardableOutputStream(outputStream);
    JsonGenerator json = null;
    try {
      json = new JsonFactory().createGenerator(target);
      json.writeStartObject();
      writeContextURL(checkContextURL(options == null ? null : options.getContextURL()), json);
      writeMetadataETag(metadata, json);
      if (isODataMetadataFull) {
        json.writeStringField(constants.getType(),
            "#Collection(" + type.getFullQualifiedName().getFullQualifiedNameAsString() + ")");
      }
      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", properties.getCount(), json);
      }
      Set<List<String>> selectedPaths = null;
      if (options != null && options.getSelect() != null) {
        selectedPaths = ExpandSelectHelper.isAll(options.getSelect()) ? null
            : ExpandSelectHelper.getSelectedPaths(options.getSelect().getSelectItems());
      }
      final Set<List<String>> expandedPaths = options == null || options.getExpand() == null ? null
          : ExpandSelectHelper.getExpandedItemsPath(options.getExpand());
      json.writeFieldName(Constants.VALUE);
      json.writeStartArray();
      while (properties.hasNext()) {
        final Property element = properties.next();
        writeComplexCollectionElement(metadata, type, properties.getName(), properties.getValueType(),
            element == null ? null : element.getValue(), selectedPaths, json, expandedPaths,
            options == null ? null : options.getExpand());
      }
      json.writeEndArray();
      if (properties.getNext() != null) {
        json.writeStringField(constants.getNextLink(), properties.getNext().toASCIIString());
      }
      json.writeEndObject();
      json.close();
      json = null;
    } catch (final IOException | IllegalArgumentException e) {
      throw new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
    } finally {
      closeIncomplete(json, target);
    }
  }

  @Override
  public SerializerResult entity(final ServiceMetadata metadata, final EdmEntityType entityType,
      final Entity entity, final EntitySerializerOptions options) throws SerializerException {
    computedPropertyNames = computedPropertyNames(options);
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    omitNulls = options != null && options.isOmitNulls();

    final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      String name = entityIdBase(metadata, contextURL);
      writeEntity(metadata, entityType, entity, contextURL,
          options == null ? null : options.getExpand(),
          null,
          options == null ? null : options.getSelect(),
          options == null ? false : options.getWriteOnlyReferences(),
          null, name,
          json);

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException | IllegalArgumentException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  ContextURL checkContextURL(final ContextURL contextURL) throws SerializerException {
    if (isODataMetadataNone) {
      return null;
    } else if (contextURL == null) {
      throw new SerializerException("ContextURL null!", SerializerException.MessageKeys.NO_CONTEXT_URL);
    }
    return contextURL;
  }

  protected void writeEntitySet(final ServiceMetadata metadata, final EdmEntityType entityType,
      final AbstractEntityCollection entitySet, final ExpandOption expand, Integer toDepth, final SelectOption select,
      final boolean onlyReference, final Set<String> ancestors, String name, final JsonGenerator json)
          throws IOException, SerializerException, IllegalArgumentException {
    json.writeStartArray();
    for (final Entity entity : entitySet) {
      if (onlyReference) {
        json.writeStartObject();
        final String entityId = getEntityId(entity, entityType, name);
        if (entityId != null) {
          json.writeStringField(constants.getId(), entityId);
        } else {
          json.writeNullField(constants.getId());
        }
        json.writeEndObject();
      } else {
        writeEntity(metadata, entityType, entity, null, expand, toDepth, select, false, ancestors, name, json);
      }
    }
    json.writeEndArray();
  }

  /**
   * Get the ascii representation of the entity id
   * or thrown an {@link SerializerException} if id is <code>null</code>.
   *
   * @param entity the entity
   * @param entityType 
   * @param name 
   * @return ascii representation of the entity id
   */
  private String getEntityId(Entity entity, EdmEntityType entityType, String name) throws SerializerException {
    if (entity != null && entity.getId() == null) {
      if (entityType == null || entityType.getKeyPredicateNames() == null
          || entityType.getKeyPredicateNames().isEmpty()
          || name == null) {
        // Transient entity — no persistent identity
        return null;
      }
      try {
        final UriHelper uriHelper = new UriHelperImpl();
        entity.setId(URI.create(name + '(' + uriHelper.buildKeyPredicate(entityType, entity) + ')'));
      } catch (SerializerException e) {
        // Key predicates cannot be built (e.g., missing key property values) — treat as transient
        return null;
      }
    }
    return entity == null || entity.getId() == null ? null : entity.getId().toASCIIString();
  }

  /**
   * The base an id is computed against for entities of the response's top level: the context URL's
   * entity set, singleton or path. A context URL that names only an entity type - a function or an
   * action returning entities without an entity set - gives none: such entities are not addressable
   * ([OData-JSON] section 4.5.8: transient entities), so no id may be made up from the type name.
   */
  private static String entityIdBase(final ServiceMetadata metadata, final ContextURL contextURL) {
    final String name = contextURL == null ? null : contextURL.getEntitySetOrSingletonOrType();
    if (name == null || metadata == null || metadata.getEdm() == null
        || name.indexOf('.') < 0 || name.indexOf('/') >= 0 || name.indexOf('(') >= 0) {
      return name;
    }
    try {
      return metadata.getEdm().getEntityType(new FullQualifiedName(name)) == null ? name : null;
    } catch (final EdmException | IllegalArgumentException e) {
      return name;
    }
  }

  /**
   * The entity set or singleton the entities of an expanded navigation property belong to, resolved
   * through the navigation property binding of {@code parentName} ([OData-CSDL] section 13.4), or
   * {@code null} when it cannot be resolved (no binding, a containment or a derived-type path, or a
   * parent that is not an entity set or singleton, such as a complex property). Entities without an
   * id of their own then stay without one instead of being given the parent's entity set name.
   */
  private static String relatedBindingTargetName(final ServiceMetadata metadata, final String parentName,
      final EdmNavigationProperty property) {
    if (parentName == null || metadata == null || metadata.getEdm() == null) {
      return null;
    }
    try {
      final EdmEntityContainer container = metadata.getEdm().getEntityContainer();
      if (container == null) {
        return null;
      }
      EdmBindingTarget parent = container.getEntitySet(parentName);
      if (parent == null) {
        parent = container.getSingleton(parentName);
      }
      final EdmBindingTarget target = parent == null ? null : parent.getRelatedBindingTarget(property.getName());
      return target == null ? null : target.getName();
    } catch (final EdmException e) {
      return null;
    }
  }

  /**
   * The key the cycle detection of an expanded entity uses: its id, or - for an entity whose id cannot
   * be resolved - its type and key predicate, so that a cyclic in-memory graph is still cut off.
   */
  private static String cycleKey(final Entity entity, final EdmEntityType entityType, final String entityId) {
    if (entityId != null) {
      return entityId;
    }
    if (entity == null || entityType == null || entityType.getKeyPredicateNames() == null
        || entityType.getKeyPredicateNames().isEmpty()) {
      return null;
    }
    try {
      return entityType.getFullQualifiedName().getFullQualifiedNameAsString()
          + '(' + new UriHelperImpl().buildKeyPredicate(entityType, entity) + ')';
    } catch (final SerializerException e) {
      return null;
    }
  }

  private boolean areKeyPredicateNamesSelected(SelectOption select, EdmEntityType type) {
    if (select == null || ExpandSelectHelper.isAll(select)) {
      return true;
    }
    final Set<String> selected = ExpandSelectHelper.getSelectedPropertyNames(select.getSelectItems());
    for (String key : type.getKeyPredicateNames()) {
      if (!selected.contains(key)) {
        return false;
      }
    }
    return true;
  }

  protected void writeEntity(final ServiceMetadata metadata, final EdmEntityType entityType, final Entity entity,
      final ContextURL contextURL, final ExpandOption expand, Integer toDepth, 
      final SelectOption select, final boolean onlyReference, Set<String> ancestors, 
      String name, final JsonGenerator json)
      throws IOException, SerializerException, IllegalArgumentException {
    boolean cycle = false;
    final String entityId = getEntityId(entity, entityType, name);
    final String cycleKey = expand == null ? null : cycleKey(entity, entityType, entityId);
    if (expand != null) {
      if (ancestors == null) {
        ancestors = new HashSet<>();
      }
      // Entities with neither an id nor a key (transient entities) cannot be told apart, so they
      // are not checked for cycles.
      cycle = cycleKey != null && !ancestors.add(cycleKey);
    }
    // An entity reference carries the id and nothing else ([OData-JSON] section 14).
    final boolean reference = cycle || onlyReference;
    try {
      json.writeStartObject();
      if (!isODataMetadataNone) {
        // top-level entity
        if (contextURL != null) {
          writeContextURL(contextURL, json);
          writeMetadataETag(metadata, json);
        }
        if (!reference && entity.getETag() != null) {
          json.writeStringField(constants.getEtag(), entity.getETag());
        }
        if (!reference && entityType.hasStream()) {
          if (entity.getMediaETag() != null) {
            json.writeStringField(constants.getMediaEtag(), entity.getMediaETag());
          }
          if (entity.getMediaContentType() != null) {
            json.writeStringField(constants.getMediaContentType(), entity.getMediaContentType());
          }
          if (entity.getMediaContentSource() != null) {
            json.writeStringField(constants.getMediaReadLink(), entity.getMediaContentSource().toASCIIString());
          }
          if (entity.getMediaEditLinks() != null && !entity.getMediaEditLinks().isEmpty()) {
            json.writeStringField(constants.getMediaEditLink(), entity.getMediaEditLinks().get(0).getHref());
          }
        }
      }
      if (reference) {
        if (entityId != null) {
          json.writeStringField(constants.getId(), entityId);
        } else {
          json.writeNullField(constants.getId());
        }
      } else {
        final EdmEntityType resolvedType = resolveEntityType(metadata, entityType, entity.getType());
        if ((!isODataMetadataNone && !resolvedType.equals(entityType)) || isODataMetadataFull) {
          // the resolved type, not the raw type name: an entity built without one has the declared type
          json.writeStringField(constants.getType(),
              "#" + resolvedType.getFullQualifiedName().getFullQualifiedNameAsString());
        }
        if ((!isODataMetadataNone && !areKeyPredicateNamesSelected(select, resolvedType)) || isODataMetadataFull) {
          final String resolvedId = getEntityId(entity, resolvedType, name);
          if (resolvedId != null) {
            json.writeStringField(constants.getId(), resolvedId);
          } else {
            json.writeNullField(constants.getId());
          }
        }
        
        if (isODataMetadataFull) {
          if (entity.getSelfLink() != null) {
            json.writeStringField(constants.getReadLink(), entity.getSelfLink().getHref());
          }
          if (entity.getEditLink() != null) {
            json.writeStringField(constants.getEditLink(), entity.getEditLink().getHref());
          }
        }
        instanceAnnotSerializer.writeInstanceAnnotationsOnEntity(entity.getAnnotations(), json);        
        writeProperties(metadata, resolvedType, entity.getProperties(), select, json, entity, expand);
        writeNavigationProperties(metadata, resolvedType, entity, expand, toDepth, ancestors, name, json);
        writeOperations(entity.getOperations(), json);      
      }
      json.writeEndObject();
    } finally {
      if (expand != null && !cycle && ancestors != null && cycleKey != null) {
        ancestors.remove(cycleKey);
      }
    }
  }

  private void writeOperations(final List<Operation> operations, final JsonGenerator json)
      throws IOException {
    if (isODataMetadataFull) {
      for (Operation operation : operations) {
        json.writeObjectFieldStart(operation.getMetadataAnchor());
        json.writeStringField(Constants.ATTR_TITLE, operation.getTitle());
        json.writeStringField(Constants.ATTR_TARGET, operation.getTarget().toASCIIString());
        json.writeEndObject();
      }
    }
  }

  protected EdmEntityType resolveEntityType(final ServiceMetadata metadata, final EdmEntityType baseType,
      final String derivedTypeName) throws SerializerException {
    if (derivedTypeName == null ||
        baseType.getFullQualifiedName().getFullQualifiedNameAsString().equals(derivedTypeName)) {
      return baseType;
    }
    EdmEntityType derivedType = metadata.getEdm().getEntityType(new FullQualifiedName(derivedTypeName));
    if (derivedType == null) {
      throw new SerializerException("EntityType not found",
          SerializerException.MessageKeys.UNKNOWN_TYPE, derivedTypeName);
    }
    EdmEntityType type = derivedType.getBaseType();
    while (type != null) {
      if (type.getFullQualifiedName().equals(baseType.getFullQualifiedName())) {
        return derivedType;
      }
      type = type.getBaseType();
    }
    throw new SerializerException("Wrong base type",
        SerializerException.MessageKeys.WRONG_BASE_TYPE, derivedTypeName,
            baseType.getFullQualifiedName().getFullQualifiedNameAsString());
  }

  protected EdmComplexType resolveComplexType(final ServiceMetadata metadata, final EdmComplexType baseType,
      final String derivedTypeName) throws SerializerException {
      
    String fullQualifiedName = baseType.getFullQualifiedName().getFullQualifiedNameAsString();
    if (derivedTypeName == null ||
      fullQualifiedName.equals(derivedTypeName)) {
      return baseType;
    }
    EdmComplexType derivedType = metadata.getEdm().getComplexType(new FullQualifiedName(derivedTypeName));
    if (derivedType == null) {
      throw new SerializerException("Complex Type not found",
          SerializerException.MessageKeys.UNKNOWN_TYPE, derivedTypeName);
    }
    EdmComplexType type = derivedType.getBaseType();
    while (type != null) {
      if (type.getFullQualifiedName().equals(baseType.getFullQualifiedName())) {
        return derivedType;
      }
      type = type.getBaseType();
    }
    throw new SerializerException("Wrong base type",
        SerializerException.MessageKeys.WRONG_BASE_TYPE, derivedTypeName,
            baseType.getFullQualifiedName().getFullQualifiedNameAsString());
  }

  protected void writeProperties(final ServiceMetadata metadata, final EdmStructuredType type,
      final List<Property> properties,
      final SelectOption select, final JsonGenerator json, Linked linked, ExpandOption expand)
      throws IOException, SerializerException, IllegalArgumentException {
    final boolean all = ExpandSelectHelper.isAll(select);
    final Set<String> selected = all ? new HashSet<>() :
        ExpandSelectHelper.getSelectedPropertyNames(select.getSelectItems());
    Set<List<String>> expandedPaths = ExpandSelectHelper.getExpandedItemsPath(expand);
    final Map<String, Property> propertyMap = new HashMap<>();
    for (final Property p : properties) {
      propertyMap.put(p.getName(), p);
    }
    addKeyPropertiesToSelected(selected, type, propertyMap);
    // OLINGO-1307: Include complex properties referenced by $expand even when not in $select
    if (!all && !expandedPaths.isEmpty()) {
      for (List<String> path : expandedPaths) {
        if (!path.isEmpty()) {
          selected.add(path.get(0));
        }
      }
    }
    for (final String propertyName : type.getPropertyNames()) {
      if (all || selected.contains(propertyName)) {
        final EdmProperty edmProperty = type.getStructuralProperty(propertyName);
        final Property property = propertyMap.get(propertyName);
        final Set<List<String>> selectedPaths = all || edmProperty.isPrimitive() ? null :
            ExpandSelectHelper.getSelectedPaths(select.getSelectItems(), propertyName);
        writeProperty(metadata, edmProperty, property, selectedPaths, json, expandedPaths, linked, expand);
      }
    }
    writeDynamicProperties(metadata, type, properties, selected, all, json);
  }

  /**
   * Writes an open type's dynamic (undeclared) properties, i.e. instance properties that have no
   * matching declared structural or navigation property on {@code type}. No-op for closed types, which
   * keeps today's behavior of silently dropping undeclared instance properties there unchanged. Shared
   * by both the entity/top-level-complex properties loop ({@link #writeProperties}) and the nested
   * complex-value properties loop ({@link #writeComplexValue}); {@code selected}/{@code all} follow the
   * same selection convention the declared-properties loop at the call site uses (an empty/unused
   * {@code selected} when {@code all} is {@code true}), so this method does not need to know which of
   * the two selection representations (entity {@code SelectOption} vs. complex {@code selectedPaths})
   * the caller derived them from.
   *
   * @param metadata service metadata, kept for symmetry with sibling writer methods (currently unused)
   * @param type the structured type the properties belong to
   * @param properties the instance's full property list (declared and dynamic)
   * @param selected the selected dynamic property names when {@code all} is {@code false}
   * @param all whether every property is selected (no $select, or a $select containing {@code *})
   * @param json the JSON generator to write to
   */
  private static Set<String> computedPropertyNames(final EntitySerializerOptions options) {
    return options == null ? Collections.emptySet() : computedPropertyNames(options.getCompute());
  }

  private static Set<String> computedPropertyNames(final EntityCollectionSerializerOptions options) {
    return options == null ? Collections.emptySet() : computedPropertyNames(options.getCompute());
  }

  /** @return the aliases a $compute option defines, i.e. the properties it produces per instance */
  private static Set<String> computedPropertyNames(final ComputeOption compute) {
    if (compute == null) {
      return Collections.emptySet();
    }
    final Set<String> names = new HashSet<>();
    for (final ComputeExpression expression : compute.getExpressions()) {
      names.add(expression.getAlias());
    }
    return names;
  }

  private void writeDynamicProperties(final ServiceMetadata metadata, final EdmStructuredType type,
      final List<Property> properties, final Set<String> selected, final boolean all,
      final JsonGenerator json) throws IOException, SerializerException {
    if (!type.isOpenType() && computedPropertyNames.isEmpty()) {
      return;
    }
    final Set<String> declaredNames = new HashSet<>(type.getPropertyNames());
    final Set<String> navigationNames = new HashSet<>(type.getNavigationPropertyNames());
    for (final Property property : properties) {
      final String name = property.getName();
      if (declaredNames.contains(name) || navigationNames.contains(name)) {
        continue;
      }
      // A closed type has no dynamic properties of its own -- only what $compute produced. Anything
      // else undeclared there is internal (a media entity's $value, for one) and must stay unwritten.
      if (!type.isOpenType() && !computedPropertyNames.contains(name)) {
        continue;
      }
      if (all || selected.contains(name)) {
        writeDynamicProperty(property, json);
      }
    }
  }

  /**
   * Writes a single dynamic (undeclared) property's <code>name@odata.type</code> annotation (when
   * required) and value, reusing the same {@link #writePrimitive}/{@link #writePrimitiveCollection}
   * value-writing helpers the declared-properties path uses.
   *
   * <p>Dynamic properties carry their type as a plain <code>"Edm.X"</code>-form string on
   * {@link Property#getType()} (see {@link EdmPrimitiveTypeKind#valueOfFQN(String)}). A missing or
   * unresolvable type string is treated defensively as <code>Edm.String</code>: this codebase's own
   * tecsvc test data seeds dynamic properties with a {@code null} type (see {@code DataCreator}), so a
   * best-effort inference from the Java value's class is attempted first, falling back to
   * <code>Edm.String</code> only when no value is available to infer from either.
   *
   * @param property the dynamic property to write
   * @param json the JSON generator to write to
   */
  private void writeDynamicProperty(final Property property, final JsonGenerator json)
      throws IOException, SerializerException {
    final String name = property.getName();
    final boolean isCollection = property.isCollection();
    final EdmPrimitiveTypeKind kind = resolveDynamicPropertyTypeKind(property, isCollection);
    final EdmPrimitiveType edmType = EdmPrimitiveTypeFactory.getInstance(kind);
    if (!isODataMetadataNone && (isODataMetadataFull || !JSON_NATIVE_DYNAMIC_KINDS.contains(kind))) {
      json.writeStringField(name + constants.getType(),
          isCollection ? "#Collection(" + kind.name() + ")" : "#" + kind.name());
    }
    json.writeFieldName(name);
    if (isCollection) {
      writePrimitiveCollection(edmType, property, null, null, null, null, null, json);
    } else {
      try {
        writePrimitive(edmType, property, null, null, null, null, null, json);
      } catch (final EdmPrimitiveTypeException e) {
        throw new SerializerException("Wrong value for property!", e,
            SerializerException.MessageKeys.WRONG_PROPERTY_VALUE, name,
            property.getValue() == null ? null : property.getValue().toString());
      }
    }
  }

  /**
   * Resolves the {@link EdmPrimitiveTypeKind} used to write a dynamic property's value; see
   * {@link #writeDynamicProperty} for the null/unresolvable-type fallback rationale.
   */
  private EdmPrimitiveTypeKind resolveDynamicPropertyTypeKind(final Property property,
      final boolean isCollection) {
    final String typeName = property.getType();
    if (typeName != null) {
      try {
        return EdmPrimitiveTypeKind.valueOfFQN(typeName);
      } catch (final IllegalArgumentException e) {
        // unresolvable stored/annotated type string; fall through to defensive inference below
      }
    }
    final Object sampleValue = isCollection ? firstNonNullElement(property) : property.getValue();
    return sampleValue == null ? EdmPrimitiveTypeKind.String : inferDynamicPrimitiveTypeKind(sampleValue);
  }

  private Object firstNonNullElement(final Property property) {
    for (final Object element : property.asCollection()) {
      if (element != null) {
        return element;
      }
    }
    return null;
  }

  /** Infers an {@link EdmPrimitiveTypeKind} from a dynamic property's Java value class. */
  private EdmPrimitiveTypeKind inferDynamicPrimitiveTypeKind(final Object value) {
    if (value instanceof Short) {
      return EdmPrimitiveTypeKind.Int16;
    } else if (value instanceof Integer) {
      return EdmPrimitiveTypeKind.Int32;
    } else if (value instanceof Long) {
      return EdmPrimitiveTypeKind.Int64;
    } else if (value instanceof Boolean) {
      return EdmPrimitiveTypeKind.Boolean;
    } else if (value instanceof Float) {
      return EdmPrimitiveTypeKind.Single;
    } else if (value instanceof Double) {
      return EdmPrimitiveTypeKind.Double;
    } else if (value instanceof BigDecimal) {
      return EdmPrimitiveTypeKind.Decimal;
    } else if (value instanceof UUID) {
      return EdmPrimitiveTypeKind.Guid;
    } else if (value instanceof Byte) {
      return EdmPrimitiveTypeKind.SByte;
    }
    return EdmPrimitiveTypeKind.String;
  }

  private void addKeyPropertiesToSelected(Set<String> selected, EdmStructuredType type,
      Map<String, Property> propertyMap) {
    if (!selected.isEmpty() && type instanceof EdmEntityType edmEntityType) {
      List<String> keyNames = edmEntityType.getKeyPredicateNames();
      for (String key : keyNames) {
        if (!selected.contains(key) && propertyMap.containsKey(key)) {
          selected.add(key);
        }
      }
    }
  }

  protected void writeNavigationProperties(final ServiceMetadata metadata,
      final EdmStructuredType type, final Linked linked, final ExpandOption expand, final Integer toDepth,
      final Set<String> ancestors, final String name, final JsonGenerator json) 
          throws SerializerException, IOException, IllegalArgumentException {
    if (isODataMetadataFull) {
      for (final String propertyName : type.getNavigationPropertyNames()) {
        final Link navigationLink = linked.getNavigationLink(propertyName);
        if (navigationLink != null) {
          json.writeStringField(propertyName + constants.getNavigationLink(), navigationLink.getHref());
        } else if (linked instanceof Entity && linked.getId() != null) {
          json.writeStringField(propertyName + constants.getNavigationLink(),
              linked.getId().toASCIIString() + "/" + propertyName);
        }
        final Link associationLink = linked.getAssociationLink(propertyName);
        if (associationLink != null) {
          json.writeStringField(propertyName + constants.getAssociationLink(), associationLink.getHref());
        }
      }
    }
    if ((toDepth != null && toDepth > 1) || (toDepth == null && ExpandSelectHelper.hasExpand(expand))) {
      final ExpandItem expandAll = ExpandSelectHelper.getExpandAll(expand);
      for (final String propertyName : type.getNavigationPropertyNames()) {
        final ExpandItem innerOptions = ExpandSelectHelper.getExpandItemBasedOnType(expand.getExpandItems(),
            propertyName, type, name);
        if (innerOptions != null || expandAll != null || toDepth != null) {
          Integer levels = null;
          final EdmNavigationProperty property = type.getNavigationProperty(propertyName);
          final Link navigationLink = linked.getNavigationLink(property.getName());
          ExpandOption childExpand = null;
          LevelsExpandOption levelsOption = null;
          if (innerOptions != null) {
            levelsOption = innerOptions.getLevelsOption();
            if (levelsOption == null) {
              childExpand = innerOptions.getExpandOption();
            } else {
              ExpandOptionImpl combined = new ExpandOptionImpl().addExpandItem(innerOptions);
              // Preserve nested $expand items so they are processed at the next level
              // (e.g., $expand=toB within $expand=toChildren($level=1;$expand=toB))
              ExpandOption nestedExpand = innerOptions.getExpandOption();
              if (nestedExpand != null) {
                for (ExpandItem nestedItem : nestedExpand.getExpandItems()) {
                  combined.addExpandItem(nestedItem);
                }
              }
              childExpand = combined;
            }
          } else if (expandAll != null) {
            levels = 1;
            levelsOption = expandAll.getLevelsOption();
            childExpand = new ExpandOptionImpl().addExpandItem(expandAll);
          }

          if (levelsOption != null) {
            levels = levelsOption.isMax() ? Integer.MAX_VALUE : levelsOption.getValue();
          }
          if (toDepth != null) {
            levels = toDepth - 1;
            childExpand = expand;
          }

          writeExpandedNavigationProperty(metadata, property, navigationLink,
            childExpand, levels,
            innerOptions == null ? null : innerOptions.getSelectOption(),
            innerOptions == null ? null : innerOptions.getCountOption(),
            innerOptions == null ? false : innerOptions.hasCountPath(),
            innerOptions == null ? false : innerOptions.isRef(),
            ancestors, name,
            json);
        }
      }
    }
  }

  private void writeExpandedStreamProperty(ExpandOption expand, String propertyName, EdmProperty edmProperty,
      Linked linked, ExpandItem expandAll, JsonGenerator json) throws SerializerException,
      IllegalArgumentException, IOException {
    final ExpandItem innerOptions = ExpandSelectHelper.getExpandItem(expand.getExpandItems(), propertyName);
    // Per OData spec, $expand=* only expands navigation properties, not stream properties.
    // Stream properties must be explicitly named in $expand to be included.
    if (innerOptions != null) {
      if(constants instanceof Constantsv00){
        throw new SerializerException("Expand not supported for Stream Property Type!",
            SerializerException.MessageKeys.UNSUPPORTED_OPERATION_TYPE, "expand", edmProperty.getName());
      }
      Property property = null;
      if (linked instanceof Entity entity) {
        property = (Property) entity.getProperty(propertyName);
      } else if (linked instanceof ComplexValue complexValue) {
        List<Property> properties = complexValue.getValue();
        for (Property prop : properties) {
          if (prop.getName().equals(propertyName)) {
            property = prop;
            break;
          }
        }
      }
       
      if((property == null || property.isNull()) && edmProperty.isNullable() == Boolean.FALSE ){
        throw new SerializerException("Non-nullable property not present!",
            SerializerException.MessageKeys.MISSING_PROPERTY, edmProperty.getName());
      }
      Link link = (Link) property.getValue();
      Property stream = link.getInlineEntity().getProperty(propertyName);
      Object value = stream.getValue();
      byte[] decodedBytes = value instanceof byte[]
          ? decodeLenientUrlSafeBase64((byte[]) value)
          : Base64.getUrlDecoder().decode((String) value);
      json.writeStringField(propertyName, new String(decodedBytes, java.nio.charset.StandardCharsets.UTF_8));
    }
  }

  protected void writeExpandedNavigationProperty(
      final ServiceMetadata metadata, final EdmNavigationProperty property,
      final Link navigationLink, final ExpandOption innerExpand,
      Integer toDepth, final SelectOption innerSelect, final CountOption innerCount,
      final boolean writeOnlyCount, final boolean writeOnlyRef, final Set<String> ancestors,
      String name, final JsonGenerator json) throws IOException, SerializerException, IllegalArgumentException {
    // The expanded entities belong to the binding target of the navigation property, not to the
    // entity set of the entity being written; ids are computed against that target.
    final String targetName = relatedBindingTargetName(metadata, name, property);

    if (property.isCollection()) {
      if (writeOnlyCount) {
        if (navigationLink == null || navigationLink.getInlineEntitySet() == null) {
          writeInlineCount(property.getName(), 0, json);
        } else {
          writeInlineCount(property.getName(), navigationLink.getInlineEntitySet().getCount(), json);
        }
      } else {
        if (navigationLink == null || navigationLink.getInlineEntitySet() == null) {
          if (innerCount != null && innerCount.getValue()) {
            writeInlineCount(property.getName(), 0, json);
          }
          json.writeFieldName(property.getName());
          json.writeStartArray();
          json.writeEndArray();
        } else {
          final EntityCollection inlineEntitySet = navigationLink.getInlineEntitySet();
          if (innerCount != null && innerCount.getValue()) {
            writeInlineCount(property.getName(), inlineEntitySet.getCount(), json);
          }
          json.writeFieldName(property.getName());
          writeEntitySet(metadata, property.getType(), inlineEntitySet, innerExpand, toDepth,
              innerSelect, writeOnlyRef, ancestors, targetName, json);

          final URI nextLink = inlineEntitySet.getNext();
          if (nextLink != null) {
            json.writeStringField(navigationLink.getTitle() + constants.getNextLink(), nextLink.toASCIIString());
          }
        }
      }
    } else {
      json.writeFieldName(property.getName());
      if (navigationLink == null || navigationLink.getInlineEntity() == null) {
        json.writeNull();
      } else {
        writeEntity(metadata, property.getType(), navigationLink.getInlineEntity(), null,
            innerExpand, toDepth, innerSelect, writeOnlyRef, ancestors, targetName, json);
      }
    }
  }
  
  private boolean isStreamProperty(EdmProperty edmProperty) {
    final EdmType type = edmProperty.getType();
    return (edmProperty.isPrimitive() && type == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Stream));    
  }

  /**
   * Writes the media* control information of a stream property ([OData-JSON] section 9, "the stream
   * property MAY be annotated to provide the read link, edit link, media type, and ETag of the
   * media stream through a set of media* control information").
   *
   * <p>Section 4.5.12 makes at least one of {@code mediaEditLink}/{@code mediaReadLink} mandatory
   * in responses "if they don't follow standard URL conventions as defined in [OData-URL] or if
   * metadata=full is requested", and section 3.1.1 makes control information mandatory at
   * metadata=minimal "for cases where actual values are not the same as the computed values".
   * Nothing at all is written at metadata=none (section 4.5.12, last sentence).</p>
   *
   * <p>What counts as the computed link is not spelled out by the specification; this service
   * treats it as the containing entity's edit link (or, absent one, its id) followed by the stream
   * property's name. When the containing object is not an entity - a stream property inside a
   * complex value - nothing is computable and the link is always written, which section 3.1.1
   * permits ("and MAY appear otherwise").</p>
   *
   * <p>The data model carries a single {@link Link} per stream property, so at most one of the two
   * links can ever be written; the section 4.5.12 case of a read link that differs from the edit
   * link is therefore not representable here.</p>
   */
  private void writeStreamPropertyControlInformation(final String name, final Property property,
      final Linked linked, final JsonGenerator json) throws IOException {
    if (isODataMetadataNone || property == null || !(property.getValue() instanceof Link stream)) {
      return;
    }
    if (stream.getMediaETag() != null) {
      json.writeStringField(name + constants.getMediaEtag(), stream.getMediaETag());
    }
    if (stream.getType() != null) {
      json.writeStringField(name + constants.getMediaContentType(), stream.getType());
    }
    if (isODataMetadataFull || !isComputedStreamLink(name, stream.getHref(), linked)) {
      // Preserved from the original metadata=full-only code: only an explicit read-link rel writes
      // a read link; a null rel or an explicit edit-link rel writes an edit link.
      final boolean readLink = Constants.NS_MEDIA_READ_LINK_REL.equals(stream.getRel());
      json.writeStringField(name + (readLink ? constants.getMediaReadLink() : constants.getMediaEditLink()),
          stream.getHref());
    }
  }

  /**
   * @return whether {@code href} is exactly the link this service would compute for the stream
   *         property {@code name} of {@code linked}, and may therefore be left out of a
   *         metadata=minimal response
   */
  private boolean isComputedStreamLink(final String name, final String href, final Linked linked) {
    if (href == null || !(linked instanceof Entity entity)) {
      return false;
    }
    final String base = entity.getEditLink() != null && entity.getEditLink().getHref() != null
        ? entity.getEditLink().getHref()
        : entity.getId() == null ? null : entity.getId().toASCIIString();
    return base != null && href.equals(base + (base.endsWith("/") ? "" : "/") + name);
  }

  protected void writeProperty(final ServiceMetadata metadata,
      final EdmProperty edmProperty, final Property property,
      final Set<List<String>> selectedPaths, final JsonGenerator json, 
      Set<List<String>> expandedPaths, Linked linked, ExpandOption expand)
      throws IOException, SerializerException, IllegalArgumentException  {
	
	instanceAnnotSerializer.writeInstanceAnnotationsOnProperties(edmProperty, property, json);
    boolean isStreamProperty = isStreamProperty(edmProperty);
    if (isPropertyOmittedByOmitValuesPreference(edmProperty, property, isStreamProperty)) {
      return;
    }
    writePropertyType(edmProperty, json);
    if (property != null && property.getCount() != null) {
      // A collection-valued property counted by a $select option carries its count alongside it
      // ([OData-Protocol] 11.2.5.1); the annotation precedes the property, as annotations do.
      writeInlineCount(edmProperty.getName(), property.getCount(), json);
    }
    if (isStreamProperty) {
      writeStreamPropertyControlInformation(edmProperty.getName(), property, linked, json);
    } else {
      json.writeFieldName(edmProperty.getName());
    }
    if (property == null || property.isNull()) {
      if (edmProperty.isNullable() == Boolean.FALSE && !isStreamProperty) {
        throw new SerializerException("Non-nullable property not present!",
            SerializerException.MessageKeys.MISSING_PROPERTY, edmProperty.getName());
      } else {
        if (!isStreamProperty) {
          if (edmProperty.isCollection()) {
            json.writeStartArray();
            json.writeEndArray();
          } else {
            json.writeNull();
          }
        }
      }
    } else {
      writePropertyValue(metadata, edmProperty, property, selectedPaths, json,
          expandedPaths, linked, expand);
    }
  }

  /**
   * Whether {@link #writeProperty} must omit {@code edmProperty} entirely (no type control
   * information, no field name, no <code>null</code> literal), under the active
   * <code>omit-values=nulls</code> preference ([OData-Protocol] Section 8.2.8.6).
   *
   * <p>Gated on all of: the preference being active for this top-level write ({@link #omitNulls});
   * the property being absent or {@link Property#isNull()}; the declared property being nullable
   * (a non-nullable missing property must still hit the existing {@link SerializerException} below,
   * unaffected by this preference); not a stream property (streams never write a null literal in the
   * first place); not a collection (a null collection-valued property already serializes as
   * <code>[]</code>, never as JSON <code>null</code> — there is no null value for the preference to
   * omit); and no instance annotations present (per spec, "Properties with instance annotations are
   * not affected by this preference and MUST be included in the payload if they would be included
   * without this preference").
   *
   * <p>Dynamic (open-type) properties never reach this method — they are written by
   * {@link #writeDynamicProperties}/{@link #writeDynamicProperty}, a separate code path that this
   * preference intentionally does not touch (the OData 4.01 spec text is silent on omit-values for
   * dynamic properties; treating them as always-written is the conservative, spec-compatible choice).
   */
  private boolean isPropertyOmittedByOmitValuesPreference(final EdmProperty edmProperty,
      final Property property, final boolean isStreamProperty) {
    return omitNulls
        && (property == null || property.isNull())
        && edmProperty.isNullable() != Boolean.FALSE
        && !isStreamProperty
        && !edmProperty.isCollection()
        && (property == null || property.getAnnotations().isEmpty());
  }


  private void writePropertyType(final EdmProperty edmProperty, JsonGenerator json)
      throws SerializerException, IOException {
    if (!isODataMetadataFull) {
      return;
    }
    String typeName = edmProperty.getName() + constants.getType();
    final EdmType type = edmProperty.getType();
    if (type.getKind() == EdmTypeKind.ENUM || type.getKind() == EdmTypeKind.DEFINITION) {
      if (edmProperty.isCollection()) {
        json.writeStringField(typeName, 
            "#Collection(" + type.getFullQualifiedName().getFullQualifiedNameAsString() + ")");
      } else {
        json.writeStringField(typeName, "#" + type.getFullQualifiedName().getFullQualifiedNameAsString());
      }
    } else if (edmProperty.isPrimitive()) {
      if (edmProperty.isCollection()) {
        json.writeStringField(typeName, "#Collection(" + type.getFullQualifiedName().getName() + ")");
      } else {
        // exclude the properties that can be heuristically determined
        if (type != EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Boolean) &&
            type != EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Double) &&
            type != EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.String)) {
          json.writeStringField(typeName, "#" + type.getFullQualifiedName().getName());                  
        }
      }
    } else if (type.getKind() == EdmTypeKind.COMPLEX) {
      // non-collection case written in writeComplex method directly.
      if (edmProperty.isCollection()) {
        json.writeStringField(typeName, 
            "#Collection(" + type.getFullQualifiedName().getFullQualifiedNameAsString() + ")");
      }
    } else if (type.getKind() == EdmTypeKind.ENTITY) {
      // Non-collection case written in writeEntity directly, exactly as for a complex value above:
      // an object-valued item carries its type control information *inside* the object
      // ([OData-JSON] section 4.5.3), so a sibling "P@odata.type" would duplicate - and could
      // contradict - the "@odata.type" writeEntity writes from the instance's own type name.
      if (edmProperty.isCollection()) {
        json.writeStringField(typeName,
            "#Collection(" + type.getFullQualifiedName().getFullQualifiedNameAsString() + ")");
      }
    } else {
      throw new SerializerException("Property type not yet supported: a property value must be "
          + "primitive, enumeration, type definition, complex or entity typed, but "
          + edmProperty.getName() + " is declared as " + type.getKind() + "!",
          SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, edmProperty.getName());
    }    
  }

  private void writePropertyValue(final ServiceMetadata metadata, final EdmProperty edmProperty,
      final Property property, final Set<List<String>> selectedPaths, final JsonGenerator json, 
      Set<List<String>> expandedPaths, Linked linked, ExpandOption expand)
      throws IOException, SerializerException, IllegalArgumentException {
    final EdmType type = edmProperty.getType();
    try {
      if (edmProperty.isPrimitive()
          || type.getKind() == EdmTypeKind.ENUM || type.getKind() == EdmTypeKind.DEFINITION) {
        if (edmProperty.isCollection()) {
          writePrimitiveCollection((EdmPrimitiveType) type, property,
              edmProperty.isNullable(), edmProperty.getMaxLength(),
              edmProperty.getPrecision(), edmProperty.getScale(), edmProperty.isUnicode(), json);
        } else {
          // A stream property has no value of its own in the payload: its media* control
          // information has already been written by writeProperty, the only place where the
          // containing entity - the link the specification computes against - is in scope.
          final boolean streamProperty = isStreamProperty(edmProperty);
          if (!streamProperty) {
            writePrimitive((EdmPrimitiveType) type, property,
                edmProperty.isNullable(), edmProperty.getMaxLength(),
                edmProperty.getPrecision(), edmProperty.getScale(), edmProperty.isUnicode(), json);
          }
          // If there is expand on a stream property
          if (streamProperty && null != expand) {
            final ExpandItem expandAll = ExpandSelectHelper.getExpandAll(expand);
            try {
              writeExpandedStreamProperty(expand, property.getName(), edmProperty, linked, expandAll, json);
            } catch (IllegalArgumentException e) {
              throw new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
            }
          }
        }
      } else if (property.isComplex()) {
        if (edmProperty.isCollection()) {
          writeComplexCollection(metadata, (EdmComplexType) type, property, selectedPaths, 
              json, expandedPaths, linked, expand);
        } else {
         writeComplex(metadata, (EdmComplexType) type, property, selectedPaths, json, 
             expandedPaths, linked, expand);
        }
      } else if (type.getKind() == EdmTypeKind.ENTITY) {
        // [OData-CSDL] section 7.1 forbids an entity-typed *structural* property, so this branch is
        // reached only by an action parameter or return value ([OData-CSDL] section 12.9: the
        // parameter type "MAY be any type in scope"). [OData-JSON] section 18 then says the value is
        // written "in the JSON representation appropriate for its type", which section 6 makes a JSON
        // object and section 14 allows to be reduced to an entity reference.
        if (edmProperty.isCollection()) {
          writeEntityCollectionValue(metadata, (EdmEntityType) type, property, json);
        } else {
          writeEntityValue(metadata, (EdmEntityType) type, property, json);
        }
      } else {
        throw new SerializerException("Property type not yet supported: a property value must be "
            + "primitive, enumeration, type definition, complex or entity typed, but "
            + edmProperty.getName() + " is declared as " + type.getKind() + "!",
            SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, edmProperty.getName());
      }
    } catch (final EdmPrimitiveTypeException e) {
      throw new SerializerException("Wrong value for property!", e,
          SerializerException.MessageKeys.WRONG_PROPERTY_VALUE,
          edmProperty.getName(), property.getValue().toString());
    }
  }

  private void writeComplex(final ServiceMetadata metadata, final EdmComplexType type,
      final Property property, final Set<List<String>> selectedPaths, final JsonGenerator json, 
      Set<List<String>> expandedPaths, Linked linked, ExpandOption expand) 
          throws IOException, SerializerException, IllegalArgumentException{
        json.writeStartObject();        
        String derivedName = property.getType();
        EdmComplexType resolvedType = null;
        if (!type.getFullQualifiedName().getFullQualifiedNameAsString().
            equals(derivedName)) {
          if (type.getBaseType() != null && 
              type.getBaseType().getFullQualifiedName().getFullQualifiedNameAsString().
              equals(derivedName)) {
            resolvedType = resolveComplexType(metadata, type.getBaseType(), 
                type.getFullQualifiedName().getFullQualifiedNameAsString());
          } else {
            resolvedType = resolveComplexType(metadata, type, derivedName);
          }
        } else {
          resolvedType = resolveComplexType(metadata, type, derivedName);
        }
        if (!isODataMetadataNone && !resolvedType.equals(type) || isODataMetadataFull) {
           json.writeStringField(constants.getType(), "#" + 
        resolvedType.getFullQualifiedName().getFullQualifiedNameAsString());
        }
        
        if (null != linked) {
          if (linked instanceof Entity entity) {
            linked = entity.getProperty(property.getName()).asComplex();
          } else if (linked instanceof ComplexValue complexValue) {
            List<Property> complexProperties = complexValue.getValue();
            for (Property prop : complexProperties) {
              if (prop.getName().equals(property.getName())) {
                linked = prop.asComplex();
                break;
              }
            }
          }
          expandedPaths = expandedPaths == null || expandedPaths.isEmpty() ? null :
            ExpandSelectHelper.getReducedExpandItemsPaths(expandedPaths, property.getName());
        }
        
        writeComplexValue(metadata, resolvedType, property.asComplex().getValue(), selectedPaths,
             json, expandedPaths, linked, expand, property.getName());
        json.writeEndObject();
  }

  private void writePrimitiveCollection(final EdmPrimitiveType type, final Property property,
      final Boolean isNullable, final Integer maxLength, final Integer precision, final Integer scale,
      final Boolean isUnicode, final JsonGenerator json)
      throws IOException, SerializerException {
    json.writeStartArray();
    for (Object value : property.asCollection()) {
      writePrimitiveCollectionElement(type, property.getName(), property.getValueType(), value,
          isNullable, maxLength, precision, scale, isUnicode, json);
    }
    json.writeEndArray();
  }

  /**
   * Writes one element of a collection-valued primitive, enum or geospatial property. Shared by the
   * buffered and the streamed collection writers so the two cannot drift apart.
   */
  private void writePrimitiveCollectionElement(final EdmPrimitiveType type, final String name,
      final ValueType collectionValueType, final Object value,
      final Boolean isNullable, final Integer maxLength, final Integer precision, final Integer scale,
      final Boolean isUnicode, final JsonGenerator json)
      throws IOException, SerializerException {
    if (type == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Stream)) {
      // [OData-CSDL] section 6 allows Edm.Stream only as a property type, never inside a collection;
      // without this guard a Link element would silently be written as its bare href string.
      throw new SerializerException("Collections of Edm.Stream are not supported.",
          SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, name);
    }
    switch (collectionValueType) {
    case COLLECTION_PRIMITIVE:
    case COLLECTION_ENUM:
      try {
        writePrimitiveValue(name, type, value, isNullable, maxLength, precision, scale, isUnicode, json);
      } catch (EdmPrimitiveTypeException e) {
        throw new SerializerException("Wrong value for property!", e,
            SerializerException.MessageKeys.WRONG_PROPERTY_VALUE, name, String.valueOf(value));
      }
      break;
    case COLLECTION_GEOSPATIAL:
      // [OData-JSON] section 7.1: a geo value is a GeoJSON geometry object, in a collection just
      // as much as outside one. Routing it through writePrimitiveValue would emit the WKT literal
      // that EdmGeography*/EdmGeometry*.valueToString produces.
      try {
        writeGeoValue(name, type, (Geospatial) value, isNullable, json, null);
      } catch (EdmPrimitiveTypeException e) {
        throw new SerializerException("Wrong value for property!", e,
            SerializerException.MessageKeys.WRONG_PROPERTY_VALUE, name, String.valueOf(value));
      }
      break;
    default:
      throw new SerializerException("Property type not yet supported!",
          SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, name);
    }
  }

  private void writeComplexCollection(final ServiceMetadata metadata, final EdmComplexType type,
      final Property property, final Set<List<String>> selectedPaths, final JsonGenerator json,
      Set<List<String>> expandedPaths, Linked linked, ExpandOption expand)
      throws IOException, SerializerException, IllegalArgumentException {
    json.writeStartArray();
    final Set<List<String>> expandedPathsForElements = expandedPaths != null && !expandedPaths.isEmpty()
        ? expandedPaths : ExpandSelectHelper.getExpandedItemsPath(expand);
    for (Object value : property.asCollection()) {
      writeComplexCollectionElement(metadata, type, property.getName(), property.getValueType(), value,
          selectedPaths, json, expandedPathsForElements, expand);
    }
    json.writeEndArray();
  }

  /**
   * Writes one element of a collection-valued complex property. Shared by the buffered and the
   * streamed collection writers so the two cannot drift apart.
   */
  private void writeComplexCollectionElement(final ServiceMetadata metadata, final EdmComplexType type,
      final String name, final ValueType collectionValueType, final Object value,
      final Set<List<String>> selectedPaths, final JsonGenerator json,
      final Set<List<String>> expandedPaths, final ExpandOption expand)
      throws IOException, SerializerException, IllegalArgumentException {
    switch (collectionValueType) {
    case COLLECTION_COMPLEX:
      if (value == null) {
        // [OData-JSON] section 7.3: a null item of a collection of complex values is written as null
        json.writeNull();
        break;
      }
      if (!(value instanceof ComplexValue)) {
        throw new SerializerException("Inconsistent property type!",
            SerializerException.MessageKeys.INCONSISTENT_PROPERTY_TYPE, name);
      }
      // the same resolution as for a single complex value: an unknown type or one that is not
      // derived from the declared type is an error, not a NullPointerException or a foreign shape
      final EdmComplexType derivedType = resolveComplexType(metadata, type, ((ComplexValue) value).getTypeName());
      json.writeStartObject();
      if (isODataMetadataFull || (!isODataMetadataNone && !derivedType.equals(type))) {
        json.writeStringField(constants.getType(),
            "#" + derivedType.getFullQualifiedName().getFullQualifiedNameAsString());
      }
      final Set<List<String>> reduced = expandedPaths == null || expandedPaths.isEmpty() ? null
          : ExpandSelectHelper.getReducedExpandItemsPaths(expandedPaths, name);
      writeComplexValue(metadata, derivedType, ((ComplexValue) value).getValue(), selectedPaths, json,
          reduced, (ComplexValue) value, expand, name);
      json.writeEndObject();
      break;
    default:
      throw new SerializerException("Property type not yet supported!",
          SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, name);
    }
  }

  /**
   * Writes an entity-typed value as a JSON object ([OData-JSON] section 6), or as an entity
   * reference when the value carries nothing but its id (section 14: an entity reference "MUST
   * contain the id of the referenced entity ... but no additional properties or control
   * information").
   */
  private void writeEntityValue(final ServiceMetadata metadata, final EdmEntityType type,
      final Property property, final JsonGenerator json)
      throws IOException, SerializerException {
    final Object value = property.getValue();
    if (!(value instanceof Entity entity)) {
      throw new SerializerException("Inconsistent property type!",
          SerializerException.MessageKeys.INCONSISTENT_PROPERTY_TYPE, property.getName());
    }
    writeEntity(metadata, type, entity, null, null, null, null, isEntityReferenceOnly(entity),
        null, null, json);
  }

  /**
   * Writes a collection of entity-typed values ([OData-JSON] section 13: "each element is
   * representation of an entity or a representation of an entity reference"). The by-reference
   * decision is made per element, which is why the collection is not simply handed to
   * writeEntitySet with one flag.
   */
  private void writeEntityCollectionValue(final ServiceMetadata metadata, final EdmEntityType type,
      final Property property, final JsonGenerator json)
      throws IOException, SerializerException {
    json.writeStartArray();
    for (final Object element : property.asCollection()) {
      if (!(element instanceof Entity entity)) {
        throw new SerializerException("Inconsistent property type!",
            SerializerException.MessageKeys.INCONSISTENT_PROPERTY_TYPE, property.getName());
      }
      writeEntity(metadata, type, entity, null, null, null, null, isEntityReferenceOnly(entity),
          null, null, json);
    }
    json.writeEndArray();
  }

  /**
   * Whether the value is "just the entity reference" in the sense of [OData-JSON] section 18: an id
   * and nothing else - no properties, no navigation links, no annotations.
   */
  private static boolean isEntityReferenceOnly(final Entity entity) {
    return entity.getId() != null
        && entity.getProperties().isEmpty()
        && entity.getNavigationLinks().isEmpty()
        && entity.getAnnotations().isEmpty();
  }

  private void writePrimitive(final EdmPrimitiveType type, final Property property,
      final Boolean isNullable, final Integer maxLength, final Integer precision, final Integer scale,
      final Boolean isUnicode, final JsonGenerator json)
      throws EdmPrimitiveTypeException, IOException, SerializerException {
    if (type == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Stream)) {
      // A stream property is written by writeProperty/writeStreamPropertyControlInformation, which
      // emits media* control information and no value at all. Reaching this writer - through the
      // standalone primitive() entry point, say - would otherwise silently write the link href as
      // if it were the property value.
      throw new SerializerException("Stream properties are not serialized as primitive values.",
          SerializerException.MessageKeys.UNSUPPORTED_PROPERTY_TYPE, property.getName());
    }
    if (property.isPrimitive()) {
      writePrimitiveValue(property.getName(), type, property.asPrimitive(),
          isNullable, maxLength, precision, scale, isUnicode, json);
    } else if (property.isGeospatial()) {
      writeGeoValue(property.getName(), type, property.asGeospatial(), isNullable, json, null);
    } else if (property.isEnum()) {
      writePrimitiveValue(property.getName(), type, property.asEnum(),
          isNullable, maxLength, precision, scale, isUnicode, json);
    } else {
      throw new SerializerException("Inconsistent property type!",
          SerializerException.MessageKeys.INCONSISTENT_PROPERTY_TYPE, property.getName());
    }
  }

  protected void writePrimitiveValue(final String name, final EdmPrimitiveType type, final Object primitiveValue,
      final Boolean isNullable, final Integer maxLength, final Integer precision, final Integer scale,
      final Boolean isUnicode, final JsonGenerator json) throws EdmPrimitiveTypeException, IOException {
    final String value = type.valueToString(primitiveValue,
        isNullable, maxLength, precision, scale, isUnicode);
    // A type definition is represented as its underlying primitive type ([OData-JSON] section 7.1).
    final EdmPrimitiveType kind = type instanceof EdmTypeDefinition definition
        ? definition.getUnderlyingType() : type;
    if (value == null) {
      json.writeNull();
    } else if (kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Boolean)) {
      json.writeBoolean(Boolean.parseBoolean(value));
    } else if (kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Byte)
        || kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Double)
        || kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Int16)
        || kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Int32)
        || kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.SByte)
        || kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Single)
        || (kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Decimal)
        || kind == EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Int64))
        && !isIEEE754Compatible) {
      writeNumber(json, value);
    } else {
      json.writeString(value);
    }
  }

  /**
   * Writes a number literal produced by an EDM numeric type. The special values of Edm.Double and
   * Edm.Single have no JSON number form and are written as the strings "NaN", "INF" and "-INF"
   * ([OData-JSON] section 7.1); written raw they would make the whole payload invalid JSON.
   */
  static void writeNumber(final JsonGenerator json, final String value) throws IOException {
    if ("NaN".equals(value) || "INF".equals(value) || "-INF".equals(value)) {
      json.writeString(value);
    } else {
      json.writeNumber(value);
    }
  }

  /** Writes a geospatial value following the GeoJSON specification defined in RFC 7946. */
  protected void writeGeoValue(final String name, final EdmPrimitiveType type, final Geospatial geoValue,
      final Boolean isNullable, JsonGenerator json, SRID parentSrid)
      throws EdmPrimitiveTypeException, IOException, SerializerException {
    if (geoValue == null) {
      if (isNullable == null || isNullable) {
        json.writeNull();
      } else {
        throw new EdmPrimitiveTypeException("The literal 'null' is not allowed.");
      }
    } else {
      if (!type.getDefaultType().isAssignableFrom(geoValue.getClass())) {
        throw new EdmPrimitiveTypeException("The value type " + geoValue.getClass() + " is not supported.");
      }
      json.writeStartObject();
      json.writeStringField(Constants.ATTR_TYPE, geoValueTypeToJsonName.get(geoValue.getGeoType()));
      json.writeFieldName(geoValue.getGeoType() == Geospatial.Type.GEOSPATIALCOLLECTION ?
          Constants.JSON_GEOMETRIES :
          Constants.JSON_COORDINATES);
      json.writeStartArray();
      switch (geoValue.getGeoType()) {
      case POINT:
        writeGeoPoint(json, (Point) geoValue);
        break;
      case MULTIPOINT:
        writeGeoPoints(json, (MultiPoint) geoValue);
        break;
      case LINESTRING:
        writeGeoPoints(json, (LineString) geoValue);
        break;
      case MULTILINESTRING:
        for (final LineString lineString : (MultiLineString) geoValue) {
          json.writeStartArray();
          writeGeoPoints(json, lineString);
          json.writeEndArray();
        }
        break;
      case POLYGON:
        writeGeoPolygon(json, (Polygon) geoValue);
        break;
      case MULTIPOLYGON:
        for (final Polygon polygon : (MultiPolygon) geoValue) {
          json.writeStartArray();
          writeGeoPolygon(json, polygon);
          json.writeEndArray();
        }
        break;
      case GEOSPATIALCOLLECTION:
        for (final Geospatial element : (GeospatialCollection) geoValue) {
          writeGeoValue(name, EdmPrimitiveTypeFactory.getInstance(element.getEdmPrimitiveTypeKind()),
              element, isNullable, json, geoValue.getSrid());
        }
        break;
      }
      json.writeEndArray();
      
      if (geoValue.getSrid() != null && geoValue.getSrid().isNotDefault() 
    		  && (parentSrid == null || !parentSrid.equals(geoValue.getSrid()))) {
    	  srid(json, geoValue.getSrid());
      }
      json.writeEndObject();
    }
  }
  
  private void srid(final JsonGenerator jgen, final SRID srid) throws IOException {
    jgen.writeObjectFieldStart(Constants.JSON_CRS);
	jgen.writeStringField(Constants.ATTR_TYPE, Constants.JSON_NAME);
	jgen.writeObjectFieldStart(Constants.PROPERTIES);
	jgen.writeStringField(Constants.JSON_NAME, "EPSG:" + srid.toString());
	jgen.writeEndObject();
	jgen.writeEndObject();
  }

  private void writeGeoPoint(JsonGenerator json, final Point point) throws IOException {
    json.writeNumber(point.getX());
    json.writeNumber(point.getY());
    if (point.getZ() != 0) {
      json.writeNumber(point.getZ());
    }
  }

  private void writeGeoPoints(JsonGenerator json, final ComposedGeospatial<Point> points) throws IOException {
    for (final Point point : points) {
      json.writeStartArray();
      writeGeoPoint(json, point);
      json.writeEndArray();
    }
  }

  /**
   * Writes a GeoJSON polygon. Note: Strict verification of boundary line closure
   * and correct winding order (counter-clockwise for exterior, clockwise for interior)
   * is intentionally not performed here - such validation belongs in the Polygon constructor.
   */
  private void writeGeoPolygon(JsonGenerator json, final Polygon polygon) throws IOException {
    json.writeStartArray();
    writeGeoPoints(json, polygon.getExterior());
    json.writeEndArray();
    for (int i = 0; i < polygon.getNumberOfInteriorRings(); i++) {
      json.writeStartArray();
      writeGeoPoints(json, polygon.getInterior(i));
      json.writeEndArray();
    }
  }

  protected void writeComplexValue(final ServiceMetadata metadata,
      final EdmComplexType type, final List<Property> properties,
      final Set<List<String>> selectedPaths, final JsonGenerator json,
      Set<List<String>> expandedPaths, Linked linked, ExpandOption expand, String complexPropName)
      throws IOException, SerializerException, IllegalArgumentException {

    if (null != expandedPaths) {
      for(List<String> paths : expandedPaths) {
        if (!paths.isEmpty() && paths.size() == 1) {
          expandedPaths = ExpandSelectHelper.getReducedExpandItemsPaths(expandedPaths, paths.get(0));
        }
      }
    }

    final Map<String, Property> propertyMap = new HashMap<>();
    for (final Property p : properties) {
      propertyMap.put(p.getName(), p);
    }
    for (final String propertyName : type.getPropertyNames()) {
      final Property property = propertyMap.get(propertyName);
      if (selectedPaths == null || ExpandSelectHelper.isSelected(selectedPaths, propertyName)) {
        writeProperty(metadata, (EdmProperty) type.getProperty(propertyName), property,
            selectedPaths == null ? null : ExpandSelectHelper.getReducedSelectedPaths(selectedPaths, propertyName),
            json, expandedPaths, linked, expand);
      }
    }
    final boolean allDynamic = selectedPaths == null;
    final Set<String> selectedDynamic;
    if (allDynamic) {
      selectedDynamic = Collections.emptySet();
    } else {
      selectedDynamic = new HashSet<>();
      for (final List<String> path : selectedPaths) {
        selectedDynamic.add(path.get(0));
      }
    }
    writeDynamicProperties(metadata, type, properties, selectedDynamic, allDynamic, json);
    try {
      writeNavigationProperties(metadata, type, linked, expand, null, null, complexPropName, json);
    } catch (IllegalArgumentException e) {
      throw new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
    }
  }
    

  @Override
  public SerializerResult primitive(final ServiceMetadata metadata, final EdmPrimitiveType type,
      final Property property, final PrimitiveSerializerOptions options) throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    // PrimitiveSerializerOptions has no omit-values option; reset the shared omitNulls field so
    // it cannot leak in from a prior entity()/entityCollection() call on this same instance.
    omitNulls = false;

    final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      json.writeStartObject();
      writeContextURL(contextURL, json);
      writeMetadataETag(metadata, json);
      writeOperations(property.getOperations(), json);
      writeInstanceAnnotationsOnProperties(property, json);
      if (property.isNull() && options!=null && options.isNullable() != null && !options.isNullable()) {
        throw new SerializerException("Property value can not be null.", SerializerException.MessageKeys.NULL_INPUT);
      } else {
        json.writeFieldName(Constants.VALUE);
        writePrimitive(type, property,
            options == null ? null : options.isNullable(),
            options == null ? null : options.getMaxLength(),
            options == null ? null : options.getPrecision(),
            options == null ? null : options.getScale(),
            options == null ? null : options.isUnicode(), json);
      }
      json.writeEndObject();

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } catch (final EdmPrimitiveTypeException e) {
      cachedException = new SerializerException("Wrong value for property!", e,
          SerializerException.MessageKeys.WRONG_PROPERTY_VALUE,
          property.getName(), property.getValue().toString());
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult complex(final ServiceMetadata metadata, final EdmComplexType type,
      final Property property, final ComplexSerializerOptions options) throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    // ComplexSerializerOptions has no omit-values option; reset the shared omitNulls field so
    // it cannot leak in from a prior entity()/entityCollection() call on this same instance.
    omitNulls = false;
    try {
      final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
      final String name =  contextURL == null ? null:
        contextURL.getEntitySetOrSingletonOrType();
      CircleStreamBuffer buffer = new CircleStreamBuffer();
      outputStream = buffer.getOutputStream();
      try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
        json.writeStartObject();
        writeContextURL(contextURL, json);
        writeMetadataETag(metadata, json);
        EdmComplexType resolvedType = null;
        if (!type.getFullQualifiedName().getFullQualifiedNameAsString().
            equals(property.getType())) {
          if (type.getBaseType() != null && 
              type.getBaseType().getFullQualifiedName().getFullQualifiedNameAsString().
              equals(property.getType())) {
            resolvedType = resolveComplexType(metadata, type.getBaseType(), 
                type.getFullQualifiedName().getFullQualifiedNameAsString());
          } else {
            resolvedType = resolveComplexType(metadata, type, property.getType());
          }
        } else {
          resolvedType = resolveComplexType(metadata, type, property.getType());
        }
        if (!isODataMetadataNone && !resolvedType.equals(type) || isODataMetadataFull) {
          json.writeStringField(constants.getType(), "#" + 
        resolvedType.getFullQualifiedName().getFullQualifiedNameAsString());
        }
        writeOperations(property.getOperations(), json);
        writeInstanceAnnotationsOnProperties(property, json);
        final List<Property> values =
            property.isNull() ? List.of() : property.asComplex().getValue();
        writeProperties(metadata, type, values, options == null ? null : options == null ? null : options.getSelect(),
            json,
            property.asComplex(), options == null ? null : options.getExpand());
        if (!property.isNull() && property.isComplex()) {
          writeNavigationProperties(metadata, type, property.asComplex(),
              options == null ? null : options.getExpand(), null, null, name, json);
        }
        json.writeEndObject();

        json.close();
        outputStream.close();
        return SerializerResultImpl.with().content(buffer.getInputStream()).build();
      }
    } catch (final IOException | IllegalArgumentException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult primitiveCollection(final ServiceMetadata metadata, final EdmPrimitiveType type,
      final Property property, final PrimitiveSerializerOptions options) throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    // PrimitiveSerializerOptions has no omit-values option; reset the shared omitNulls field so
    // it cannot leak in from a prior entity()/entityCollection() call on this same instance.
    omitNulls = false;

    final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      json.writeStartObject();
      writeContextURL(contextURL, json);
      writeMetadataETag(metadata, json);
      if (isODataMetadataFull) {
        json.writeStringField(constants.getType(),  "#Collection("+type.getFullQualifiedName().getName()+")");
      }
      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", property.getCount(), json);
      }
      writeOperations(property.getOperations(), json);
      writeInstanceAnnotationsOnProperties(property, json);
      json.writeFieldName(Constants.VALUE);
      writePrimitiveCollection(type, property,
          options == null ? null : options.isNullable(),
          options == null ? null : options.getMaxLength(),
          options == null ? null : options.getPrecision(),
          options == null ? null : options.getScale(),
          options == null ? null : options.isUnicode(), json);
      json.writeEndObject();

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult complexCollection(final ServiceMetadata metadata, final EdmComplexType type,
      final Property property, final ComplexSerializerOptions options)
    		  throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    // ComplexSerializerOptions has no omit-values option; reset the shared omitNulls field so
    // it cannot leak in from a prior entity()/entityCollection() call on this same instance.
    omitNulls = false;

    final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    outputStream = buffer.getOutputStream();
    try (JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      json.writeStartObject();
      writeContextURL(contextURL, json);
      writeMetadataETag(metadata, json);
      if (isODataMetadataFull) {
        json.writeStringField(constants.getType(), 
            "#Collection(" + type.getFullQualifiedName().getFullQualifiedNameAsString() + ")");                
      }
      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", property.getCount(), json);
      }
      writeOperations(property.getOperations(), json);
      writeInstanceAnnotationsOnProperties(property, json);
      json.writeFieldName(Constants.VALUE);
      Set<List<String>> selectedPaths = null;
      if (null != options && null != options.getSelect()) {
        final boolean all = ExpandSelectHelper.isAll(options.getSelect());
        selectedPaths = all || property.isPrimitive() ? null : ExpandSelectHelper
            .getSelectedPaths(options.getSelect().getSelectItems());
      }
      Set<List<String>> expandPaths = null;
      if (null != options && null != options.getExpand()) {
        expandPaths = ExpandSelectHelper.getExpandedItemsPath(options.getExpand());
      }
      writeComplexCollection(metadata, type, property, selectedPaths, json, expandPaths, null, 
          options == null ? null : options.getExpand());
      json.writeEndObject();

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException | IllegalArgumentException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult reference(final ServiceMetadata metadata, final EdmEntitySet edmEntitySet,
      final Entity entity, final ReferenceSerializerOptions options) throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;

    
    final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    final UriHelper uriHelper = new UriHelperImpl();
    outputStream = buffer.getOutputStream();
    try (final JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {

      json.writeStartObject();
      writeContextURL(contextURL, json);
      json.writeStringField(constants.getId(), uriHelper.buildCanonicalURL(edmEntitySet, entity));
      json.writeEndObject();

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }
  }

  @Override
  public SerializerResult referenceCollection(final ServiceMetadata metadata, final EdmEntitySet edmEntitySet,
      final AbstractEntityCollection entityCollection, final ReferenceCollectionSerializerOptions options)
      throws SerializerException {
    OutputStream outputStream = null;
    SerializerException cachedException = null;
    boolean pagination = false ;

    final ContextURL contextURL = checkContextURL(options == null ? null : options.getContextURL());
    CircleStreamBuffer buffer = new CircleStreamBuffer();
    final UriHelper uriHelper = new UriHelperImpl();
    outputStream = buffer.getOutputStream();
    try (final JsonGenerator json = new JsonFactory().createGenerator(outputStream)) {
      json.writeStartObject();

      writeContextURL(contextURL, json);
      if (options != null && options.getCount() != null && options.getCount().getValue()) {
        writeInlineCount("", entityCollection.getCount(), json);
      }

      json.writeArrayFieldStart(Constants.VALUE);
      for (final Entity entity : entityCollection) {
        json.writeStartObject();
        json.writeStringField(constants.getId(), uriHelper.buildCanonicalURL(edmEntitySet, entity));
        json.writeEndObject();
      }
      json.writeEndArray();

      writeNextLink(entityCollection, json, pagination);

      json.writeEndObject();

      json.close();
      return SerializerResultImpl.with().content(buffer.getInputStream()).build();
    } catch (final IOException e) {
      cachedException =
          new SerializerException(IO_EXCEPTION_TEXT, e, SerializerException.MessageKeys.IO_EXCEPTION);
      throw cachedException;
    } finally {
      closeCircleStreamBufferOutput(outputStream, cachedException);
    }

  }

  private void writeInstanceAnnotationsOnProperties(final Property property, final JsonGenerator json)
      throws IOException, SerializerException {
    if (property != null && property.getName() != null) {
      instanceAnnotSerializer.writeInstanceAnnotationsOnProperties(property.getName(), property, json);
    }
  }

  void writeContextURL(final ContextURL contextURL, final JsonGenerator json) throws IOException {
    if (!isODataMetadataNone && contextURL != null) {
      json.writeStringField(constants.getContext(), ContextURLBuilder.create(contextURL).toASCIIString());
    }
  }

  void writeMetadataETag(final ServiceMetadata metadata, final JsonGenerator json) throws IOException {
    if (!isODataMetadataNone
        && metadata != null
        && metadata.getServiceMetadataETagSupport() != null
        && metadata.getServiceMetadataETagSupport().getMetadataETag() != null) {
      json.writeStringField(constants.getMetadataEtag(),
          metadata.getServiceMetadataETagSupport().getMetadataETag());
    }
  }

  void writeInlineCount(final String propertyName, final Integer count, final JsonGenerator json)
      throws IOException {
    if (count != null) {
      if (isIEEE754Compatible) {
        json.writeStringField(propertyName + constants.getCount(), String.valueOf(count));
      } else {
        json.writeNumberField(propertyName + constants.getCount(), count);
      }
    }
  }

  /**
   * Writes the next link, if any.
   *
   * @return whether a next link was written, that is, whether this is not the last page; the delta
   *         link belongs to the last page only ([OData-JSON] section 4.5.6)
   */
  boolean writeNextLink(final AbstractEntityCollection entitySet, final JsonGenerator json, boolean pagination)
      throws IOException {
    if (entitySet.getNext() != null) {
      json.writeStringField(constants.getNextLink(), entitySet.getNext().toASCIIString());
      return true;
    }
    return pagination;
  }

  void writeDeltaLink(final AbstractEntityCollection entitySet, final JsonGenerator json, boolean pagination)
      throws IOException {
    if (entitySet.getDeltaLink() != null && !pagination) {
      json.writeStringField(constants.getDeltaLink(), entitySet.getDeltaLink().toASCIIString());
 }
  }

  /**
   * Leniently decodes a byte array as URL-safe Base64, silently skipping invalid characters.
   * This replicates the behavior of Apache Commons {@code new Base64(true).decode(byte[])}.
   */
  private static byte[] decodeLenientUrlSafeBase64(byte[] input) {
    byte[] buf = new byte[input.length + 2];
    int len = 0;
    for (byte b : input) {
      if (b == '=') {
        break;
      }
      byte c = b;
      if (b == '-') {
        c = '+';
      } else if (b == '_') {
        c = '/';
      }
      if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
          || (c >= '0' && c <= '9') || c == '+' || c == '/') {
        buf[len++] = c;
      }
    }
    int remainder = len % 4;
    if (remainder == 1) {
      len--;
    } else if (remainder == 2) {
      buf[len++] = '=';
      buf[len++] = '=';
    } else if (remainder == 3) {
      buf[len++] = '=';
    }
    if (len == 0) {
      return new byte[0];
    }
    return Base64.getDecoder().decode(Arrays.copyOf(buf, len));
  }
}
