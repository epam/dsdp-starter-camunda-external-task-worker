/*
 * Copyright 2025 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.taskworker.telemetry;

import com.epam.digital.data.platform.taskworker.tracing.BpmnSpanData;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.common.InstrumentationScopeInfo;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.data.EventData;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.data.StatusData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("BpmnTracingSpanExporter Tests")
class BpmnTracingSpanExporterTest {

  @Mock
  private SpanExporter delegateExporter;

  @Mock
  private SpanData spanWithBpmnData;

  @Mock
  private SpanData spanWithoutBpmnData;

  @Mock
  private SpanContext spanContext;

  @Mock
  private StatusData statusData;

  @Mock
  private InstrumentationScopeInfo instrumentationScopeInfo;

  @Mock
  private Resource resource;

  @Mock
  private EventData eventData;

  @Mock
  private LinkData existingLink;

  @Captor
  private ArgumentCaptor<Collection<SpanData>> spansCaptor;

  private BpmnTracingSpanExporter bpmnExporter;
  private CompletableResultCode successResult;

  @BeforeEach
  void setUp() {
    bpmnExporter = new BpmnTracingSpanExporter(delegateExporter);
    successResult = CompletableResultCode.ofSuccess();

    // Set up common mock behaviors
    lenient().when(delegateExporter.export(any())).thenReturn(successResult);

    setupSpanWithBpmnData();
    setupSpanWithoutBpmnData();
  }

  private void setupSpanWithBpmnData() {
    Attributes attributesWithBpmn = Attributes.builder()
        .put(AttributeKey.stringKey("camunda.bpm.trace-id"), "bpmn-trace-123")
        .put(AttributeKey.stringKey("camunda.bpm.span-id"), "bpmn-span-456")
        .put(AttributeKey.stringKey("other.attribute"), "other-value")
        .build();

    lenient().when(spanWithBpmnData.getAttributes()).thenReturn(attributesWithBpmn);
    lenient().when(spanWithBpmnData.getName()).thenReturn("process-external-task");
    lenient().when(spanWithBpmnData.getSpanContext()).thenReturn(spanContext);
    lenient().when(spanWithBpmnData.getStartEpochNanos()).thenReturn(1000000L);
    lenient().when(spanWithBpmnData.getEndEpochNanos()).thenReturn(2000000L);
    lenient().when(spanWithBpmnData.getKind()).thenReturn(SpanKind.INTERNAL);
    lenient().when(spanWithBpmnData.getStatus()).thenReturn(statusData);
    lenient().when(spanWithBpmnData.hasEnded()).thenReturn(true);
    lenient().when(spanWithBpmnData.getEvents()).thenReturn(List.of(eventData));
    lenient().when(spanWithBpmnData.getInstrumentationScopeInfo()).thenReturn(instrumentationScopeInfo);
    lenient().when(spanWithBpmnData.getResource()).thenReturn(resource);
    lenient().when(spanWithBpmnData.getLinks()).thenReturn(List.of(existingLink));
  }

  private void setupSpanWithoutBpmnData() {
    Attributes attributesWithoutBpmn = Attributes.builder()
        .put(AttributeKey.stringKey("http.method"), "GET")
        .put(AttributeKey.stringKey("http.url"), "https://example.com")
        .build();

    lenient().when(spanWithoutBpmnData.getAttributes()).thenReturn(attributesWithoutBpmn);
    lenient().when(spanWithoutBpmnData.getName()).thenReturn("http-request");
  }

  @Nested
  @DisplayName("Export Tests")
  class ExportTests {

    @Test
    @DisplayName("Should export spans with BPMN enhancement")
    void shouldExportSpansWithBpmnEnhancement() {
      // given
      Collection<SpanData> inputSpans = List.of(spanWithBpmnData, spanWithoutBpmnData);

      try (MockedConstruction<BpmnSpanData> bpmnSpanMock = mockConstruction(BpmnSpanData.class);
           MockedStatic<LinkData> linkDataMock = mockStatic(LinkData.class)) {

        LinkData newLink = mock(LinkData.class);
        linkDataMock.when(() -> LinkData.create(spanContext)).thenReturn(newLink);

        // when
        CompletableResultCode result = bpmnExporter.export(inputSpans);

        // then
        assertEquals(successResult, result);
        verify(delegateExporter).export(spansCaptor.capture());

        Collection<SpanData> exportedSpans = spansCaptor.getValue();
        assertEquals(3, exportedSpans.size()); // Original 2 + 1 enhanced BPMN span

        assertTrue(exportedSpans.contains(spanWithBpmnData));
        assertTrue(exportedSpans.contains(spanWithoutBpmnData));

        // Verify BpmnSpanData was constructed
        assertEquals(1, bpmnSpanMock.constructed().size());
      }
    }

    @Test
    @DisplayName("Should export spans without BPMN data unchanged")
    void shouldExportSpansWithoutBpmnDataUnchanged() {
      // given
      Collection<SpanData> inputSpans = List.of(spanWithoutBpmnData);

      // when
      CompletableResultCode result = bpmnExporter.export(inputSpans);

      // then
      assertEquals(successResult, result);
      verify(delegateExporter).export(spansCaptor.capture());

      Collection<SpanData> exportedSpans = spansCaptor.getValue();
      assertEquals(1, exportedSpans.size());
      assertTrue(exportedSpans.contains(spanWithoutBpmnData));
    }

    @Test
    @DisplayName("Should handle empty span collection")
    void shouldHandleEmptySpanCollection() {
      // given
      Collection<SpanData> emptySpans = List.of();

      // when
      CompletableResultCode result = bpmnExporter.export(emptySpans);

      // then
      assertEquals(successResult, result);
      verify(delegateExporter).export(spansCaptor.capture());

      Collection<SpanData> exportedSpans = spansCaptor.getValue();
      assertTrue(exportedSpans.isEmpty());
    }

    @Test
    @DisplayName("Should handle multiple spans with BPMN data")
    void shouldHandleMultipleSpansWithBpmnData() {
      // given
      SpanData anotherBpmnSpan = mock(SpanData.class);
      Attributes anotherBpmnAttributes = Attributes.builder()
          .put(AttributeKey.stringKey("camunda.bpm.trace-id"), "bpmn-trace-789")
          .put(AttributeKey.stringKey("camunda.bpm.span-id"), "bpmn-span-012")
          .build();
      when(anotherBpmnSpan.getAttributes()).thenReturn(anotherBpmnAttributes);
      when(anotherBpmnSpan.getName()).thenReturn("another-process-task");
      when(anotherBpmnSpan.getSpanContext()).thenReturn(spanContext);
      when(anotherBpmnSpan.getStartEpochNanos()).thenReturn(3000000L);
      when(anotherBpmnSpan.getEndEpochNanos()).thenReturn(4000000L);
      when(anotherBpmnSpan.getKind()).thenReturn(SpanKind.INTERNAL);
      when(anotherBpmnSpan.getStatus()).thenReturn(statusData);
      when(anotherBpmnSpan.hasEnded()).thenReturn(true);
      when(anotherBpmnSpan.getEvents()).thenReturn(List.of());
      when(anotherBpmnSpan.getInstrumentationScopeInfo()).thenReturn(instrumentationScopeInfo);
      when(anotherBpmnSpan.getResource()).thenReturn(resource);
      when(anotherBpmnSpan.getLinks()).thenReturn(List.of());

      Collection<SpanData> inputSpans = List.of(spanWithBpmnData, anotherBpmnSpan);

      try (MockedConstruction<BpmnSpanData> bpmnSpanMock = mockConstruction(BpmnSpanData.class);
           MockedStatic<LinkData> linkDataMock = mockStatic(LinkData.class)) {

        LinkData newLink = mock(LinkData.class);
        linkDataMock.when(() -> LinkData.create(any(SpanContext.class))).thenReturn(newLink);

        // when
        bpmnExporter.export(inputSpans);

        // then
        verify(delegateExporter).export(spansCaptor.capture());

        Collection<SpanData> exportedSpans = spansCaptor.getValue();
        assertEquals(4, exportedSpans.size()); // Original 2 + 2 enhanced BPMN spans

        // Verify both BpmnSpanData instances were constructed
        assertEquals(2, bpmnSpanMock.constructed().size());
      }
    }

    @Test
    @DisplayName("Should handle span with only trace-id attribute")
    void shouldHandleSpanWithOnlyTraceIdAttribute() {
      // given
      SpanData partialBpmnSpan = mock(SpanData.class);
      Attributes partialAttributes = Attributes.builder()
          .put(AttributeKey.stringKey("camunda.bpm.trace-id"), "bpmn-trace-123")
          // Missing camunda.bpm.span-id
          .build();
      when(partialBpmnSpan.getAttributes()).thenReturn(partialAttributes);

      Collection<SpanData> inputSpans = List.of(partialBpmnSpan);

      // when
      bpmnExporter.export(inputSpans);

      // then
      verify(delegateExporter).export(spansCaptor.capture());

      Collection<SpanData> exportedSpans = spansCaptor.getValue();
      assertEquals(1, exportedSpans.size()); // Only original span, no enhancement
      assertTrue(exportedSpans.contains(partialBpmnSpan));
    }

    @Test
    @DisplayName("Should handle span with only span-id attribute")
    void shouldHandleSpanWithOnlySpanIdAttribute() {
      // given
      SpanData partialBpmnSpan = mock(SpanData.class);
      Attributes partialAttributes = Attributes.builder()
          .put(AttributeKey.stringKey("camunda.bpm.span-id"), "bpmn-span-456")
          // Missing camunda.bpm.trace-id
          .build();
      when(partialBpmnSpan.getAttributes()).thenReturn(partialAttributes);

      Collection<SpanData> inputSpans = List.of(partialBpmnSpan);

      // when
      bpmnExporter.export(inputSpans);

      // then
      verify(delegateExporter).export(spansCaptor.capture());

      Collection<SpanData> exportedSpans = spansCaptor.getValue();
      assertEquals(1, exportedSpans.size()); // Only original span, no enhancement
      assertTrue(exportedSpans.contains(partialBpmnSpan));
    }
  }

  @Nested
  @DisplayName("Delegate Operation Tests")
  class DelegateOperationTests {

    @Test
    @DisplayName("Should delegate flush operation")
    void shouldDelegateFlushOperation() {
      when(delegateExporter.flush()).thenReturn(successResult);

      // when
      CompletableResultCode result = bpmnExporter.flush();

      // then
      assertEquals(successResult, result);
      verify(delegateExporter).flush();
    }

    @Test
    @DisplayName("Should delegate shutdown operation")
    void shouldDelegateShutdownOperation() {
      when(delegateExporter.shutdown()).thenReturn(successResult);

      // when
      CompletableResultCode result = bpmnExporter.shutdown();

      // then
      assertEquals(successResult, result);
      verify(delegateExporter).shutdown();
    }

    @Test
    @DisplayName("Should delegate close operation")
    void shouldDelegateCloseOperation() {
      // when
      bpmnExporter.close();

      // then
      verify(delegateExporter).close();
    }

    @Test
    @DisplayName("Should handle delegate exporter returning failure")
    void shouldHandleDelegateExporterReturningFailure() {
      // given
      CompletableResultCode failureResult = CompletableResultCode.ofFailure();
      when(delegateExporter.export(any())).thenReturn(failureResult);

      Collection<SpanData> inputSpans = List.of(spanWithoutBpmnData);

      // when
      CompletableResultCode result = bpmnExporter.export(inputSpans);

      // then
      assertEquals(failureResult, result);
    }
  }
}