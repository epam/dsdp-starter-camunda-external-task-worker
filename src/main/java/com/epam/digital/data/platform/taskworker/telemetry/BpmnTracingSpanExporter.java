/*
 * Copyright 2024 EPAM Systems.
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
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.IdGenerator;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.Collection;

/**
 * Enhanced span exporter that wraps a delegate {@link SpanExporter} to provide BPMN-specific
 * distributed tracing capabilities for Camunda external task processing.
 *
 * <p>This exporter analyzes incoming spans for Camunda business process tracing information
 * and creates additional BPMN-enhanced spans to maintain proper trace correlation across
 * external task boundaries. It enables seamless tracing between Camunda process engines
 * and external task worker applications.
 *
 * <p>Key functionality includes:
 * <ul>
 *   <li>Detection of spans containing Camunda BPM tracing attributes</li>
 *   <li>Creation of linked BPMN spans with proper trace correlation</li>
 *   <li>Preservation of business process context across service boundaries</li>
 *   <li>Integration with the existing OpenTelemetry span export infrastructure</li>
 * </ul>
 *
 * <p>The exporter specifically looks for the following Camunda tracing attributes:
 * <ul>
 *   <li>{@code camunda.bpm.trace-id} - The business process trace identifier</li>
 *   <li>{@code camunda.bpm.span-id} - The parent span identifier from the process engine</li>
 * </ul>
 *
 * <p>When these attributes are found, the exporter creates additional {@link BpmnSpanData}
 * instances that maintain the business process trace context while linking to the original
 * external task spans. This enables comprehensive observability for distributed BPMN
 * process execution scenarios.
 *
 * <p>The enhanced spans include:
 * <ul>
 *   <li>Proper trace correlation using Camunda-provided trace identifiers</li>
 *   <li>Parent-child relationships with process engine spans</li>
 *   <li>Links to the original external task processing spans</li>
 *   <li>All original span attributes and metadata</li>
 * </ul>
 *
 * @see SpanExporter
 * @see BpmnSpanData
 */
@RequiredArgsConstructor
public class BpmnTracingSpanExporter implements SpanExporter {

  public static final String CAMUNDA_BPM_SPAN_ID = "camunda.bpm.span-id";
  public static final String CAMUNDA_BPM_TRACE_ID = "camunda.bpm.trace-id";
  /**
   * The delegate span exporter responsible for the actual export of spans to the tracing backend.
   * This is typically a Zipkin, Jaeger, or other OpenTelemetry-compatible span exporter.
   */
  private final SpanExporter delegate;

  /**
   * Exports spans with enhanced BPMN tracing support.
   *
   * <p>This method processes the provided spans and creates additional BPMN-enhanced spans
   * for any spans that contain Camunda business process tracing information. The enhanced
   * spans maintain a proper trace correlation with the originating business process while
   * preserving all original span data.
   *
   * <p>The export process:
   * <ol>
   *   <li>Creates a mutable copy of the original span collection</li>
   *   <li>Filters spans to identify those with Camunda BPM tracing attributes</li>
   *   <li>For each qualifying span, creates a new {@link BpmnSpanData} instance with:
   *       <ul>
   *         <li>Trace ID from the {@code camunda.bpm.trace-id} attribute</li>
   *         <li>Parent span ID from the {@code camunda.bpm.span-id} attribute</li>
   *         <li>A new randomly generated span ID</li>
   *         <li>Link to the original external task span</li>
   *         <li>All original span metadata (name, timing, attributes, etc.)</li>
   *       </ul>
   *   </li>
   *   <li>Adds the enhanced spans to the result collection</li>
   *   <li>Delegates the complete span collection to the underlying exporter</li>
   * </ol>
   *
   * <p>This approach ensures that both the original external task spans and the
   * BPMN-correlated spans are exported, providing comprehensive tracing coverage
   * for distributed business process execution.
   *
   * @param spans the collection of spans to export, must not be null
   * @return a {@link CompletableResultCode} representing the export operation status
   * @see #containsBusinessProcessTraceData(SpanData)
   * @see #newBpmnSpanData(SpanData)
   */
  @Override
  public CompletableResultCode export(@NonNull Collection<SpanData> spans) {
    var resultSpanList = new ArrayList<>(spans);

    spans.stream()
        .filter(this::containsBusinessProcessTraceData)
        .map(this::newBpmnSpanData)
        .forEach(resultSpanList::add);

    return delegate.export(resultSpanList);
  }

  /**
   * Flushes any pending spans in the delegate exporter.
   *
   * <p>This method delegates the flush operation to the underlying span exporter,
   * ensuring that any buffered spans are immediately sent to the tracing backend.
   *
   * @return a {@link CompletableResultCode} representing the flush operation status
   */
  @Override
  public CompletableResultCode flush() {
    return delegate.flush();
  }

  /**
   * Shuts down the delegate exporter gracefully.
   *
   * <p>This method delegates the shutdown operation to the underlying span exporter,
   * allowing it to complete any pending export operations and release resources.
   *
   * @return a {@link CompletableResultCode} representing the shutdown operation status
   */
  @Override
  public CompletableResultCode shutdown() {
    return delegate.shutdown();
  }

  /**
   * Closes the delegate exporter and releases associated resources.
   *
   * <p>This method delegates the close operation to the underlying span exporter
   * to ensure proper resource cleanup.
   */
  @Override
  public void close() {
    delegate.close();
  }

  /**
   * Determines whether a span contains Camunda business process tracing data.
   *
   * <p>This method examines the span's attributes to identify spans that originate
   * from Camunda external task processing and contain the necessary tracing information
   * for BPMN correlation.
   *
   * <p>A span is considered to contain business process tracing data if it has both:
   * <ul>
   *   <li>{@code camunda.bpm.trace-id} - The business process trace identifier</li>
   *   <li>{@code camunda.bpm.span-id} - The parent span identifier from the process engine</li>
   * </ul>
   *
   * <p>These attributes are typically set by the Camunda process engine when dispatching
   * external tasks and are used to maintain trace correlation between the process engine
   * and external task workers.
   *
   * @param spanData the span to examine for business process tracing attributes
   * @return {@code true} if the span contains both required Camunda tracing attributes,
   * {@code false} otherwise
   */
  private boolean containsBusinessProcessTraceData(SpanData spanData) {
    var spanDataAttributes = spanData.getAttributes().asMap();
    return spanDataAttributes.containsKey(AttributeKey.stringKey(CAMUNDA_BPM_TRACE_ID))
        && spanDataAttributes.containsKey(AttributeKey.stringKey(CAMUNDA_BPM_SPAN_ID));
  }

  /**
   * Creates a new BPMN-enhanced span data instance with proper business process correlation.
   *
   * <p>This method constructs a {@link BpmnSpanData} instance that maintains trace correlation
   * with the originating Camunda business process while preserving all original span metadata.
   * The enhanced span uses trace correlation information from the Camunda process engine
   * to ensure proper parent-child relationships in the distributed trace.
   *
   * <p>The new span includes:
   * <ul>
   *   <li><strong>Trace ID:</strong> Extracted from {@code camunda.bpm.trace-id} attribute</li>
   *   <li><strong>Parent Span ID:</strong> Extracted from {@code camunda.bpm.span-id} attribute</li>
   *   <li><strong>Span ID:</strong> Newly generated random identifier</li>
   *   <li><strong>Link:</strong> Reference to the original external task span</li>
   *   <li><strong>Metadata:</strong> All original span timing, attributes, and status information</li>
   * </ul>
   *
   * <p>The linking mechanism ensures that trace analysis tools can navigate between
   * the business process spans in the Camunda engine and the corresponding external
   * task processing spans in worker applications.
   *
   * <p><strong>Note:</strong> This method assumes that the {@link BpmnSpanData} class
   * exists and provides a builder pattern for span construction. The implementation
   * may need to be adapted based on the actual BpmnSpanData API.
   *
   * @param spanData the original span data containing Camunda tracing attributes
   * @return a new {@link BpmnSpanData} instance with BPMN correlation information
   * @see BpmnSpanData#builder()
   * @see IdGenerator#generateSpanId()
   * @see LinkData#create(io.opentelemetry.api.trace.SpanContext)
   */
  private SpanData newBpmnSpanData(SpanData spanData) {
    var traceId = spanData.getAttributes().get(AttributeKey.stringKey(CAMUNDA_BPM_TRACE_ID));
    var parentSpanId = spanData.getAttributes().get(AttributeKey.stringKey(CAMUNDA_BPM_SPAN_ID));
    var spanId = IdGenerator.random().generateSpanId();

    var links = new ArrayList<>(spanData.getLinks());
    links.add(LinkData.create(spanData.getSpanContext()));

    return BpmnSpanData.builder()
        .traceId(traceId)
        .parentSpanId(parentSpanId)
        .spanId(spanId)
        .name(spanData.getName())
        .startEpochNanos(spanData.getStartEpochNanos())
        .attributes(spanData.getAttributes())
        .endEpochNanos(spanData.getEndEpochNanos())
        .kind(spanData.getKind())
        .status(spanData.getStatus())
        .ended(spanData.hasEnded())
        .events(spanData.getEvents())
        .instrumentationScopeInfo(spanData.getInstrumentationScopeInfo())
        .resource(spanData.getResource())
        .links(links)
        .build();
  }
}
