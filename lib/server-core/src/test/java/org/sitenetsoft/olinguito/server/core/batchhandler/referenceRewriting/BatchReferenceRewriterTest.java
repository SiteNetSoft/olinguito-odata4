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
 * Copyright 2026 SiteNetSoft
 */
package org.sitenetsoft.olinguito.server.core.batchhandler.referenceRewriting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.deserializer.batch.BatchDeserializerException;

class BatchReferenceRewriterTest {

  /** A change-set part that refers to a Content-ID nobody defined is a client error (400), not a 500. */
  @Test
  void unknownContentIdReferenceIsAClientError() {
    final ODataRequest request = new ODataRequest();
    request.setRawODataPath("/$7/NavPropertyETTwoPrimOne");
    final BatchDeserializerException e = assertThrows(BatchDeserializerException.class,
        () -> new BatchReferenceRewriter().replaceReference(request));
    assertEquals(BatchDeserializerException.MessageKeys.UNKNOWN_CONTENT_ID_REFERENCE, e.getMessageKey());
    assertEquals("Content-ID reference '7' not found.", e.getLocalizedMessage());
  }
}
