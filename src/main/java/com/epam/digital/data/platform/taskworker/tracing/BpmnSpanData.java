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
package com.epam.digital.data.platform.taskworker.tracing;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.sdk.common.InstrumentationLibraryInfo;
import io.opentelemetry.sdk.common.InstrumentationScopeInfo;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.data.EventData;
import io.opentelemetry.sdk.trace.data.LinkData;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.data.StatusData;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Objects;

@Builder
@Getter
public class BpmnSpanData implements SpanData {

  private final String name;
  @Builder.Default
  private final SpanKind kind = SpanKind.INTERNAL;
  private final String traceId;
  private final String spanId;
  private final String parentSpanId;
  @Builder.Default
  private final StatusData status = StatusData.ok();
  private final long startEpochNanos;
  private final long endEpochNanos;
  private final Attributes attributes;
  @Builder.Default
  private List<LinkData> links = List.of();
  @Builder.Default
  private List<EventData> events = List.of();
  @Builder.Default
  private boolean ended = false;
  @Builder.Default
  private InstrumentationScopeInfo instrumentationScopeInfo = InstrumentationScopeInfo.empty();
  private Resource resource;


  @Override
  public SpanContext getSpanContext() {
    return SpanContext.create(traceId, spanId, TraceFlags.getDefault(), TraceState.getDefault());
  }

  @Override
  public SpanContext getParentSpanContext() {
    if (Objects.isNull(parentSpanId)) {
      return SpanContext.getInvalid();
    }
    return SpanContext.create(traceId, parentSpanId, TraceFlags.getDefault(),
        TraceState.getDefault());
  }

  @Override
  public boolean hasEnded() {
    return ended;
  }

  @Override
  public int getTotalRecordedEvents() {
    return events.size();
  }

  @Override
  public int getTotalRecordedLinks() {
    return links.size();
  }

  @Override
  public int getTotalAttributeCount() {
    return attributes.size();
  }

  /**
   * Accepted
   * The method is declared as deprecated in the OpenTelemetry SDK interface SpanData
   * (InstrumentationLibraryInfo was replaced by InstrumentationScopeInfo), but BpmnSpanData
   * must still override it to satisfy the interface contract, so it cannot be removed
   * until the method is dropped from the SDK. The method intentionally throws
   * UnsupportedOperationException, because exporters use getInstrumentationScopeInfo() instead.
   * The suppression and the method should be removed after the OpenTelemetry SDK upgrade
   * that deletes this method from SpanData.
   *
   * @deprecated use {@link #getInstrumentationScopeInfo()} instead
   */
  @Override
  @Deprecated(since = "InstrumentationLibraryInfo is deprecated")
  @SuppressWarnings("java:S1133")
  public InstrumentationLibraryInfo getInstrumentationLibraryInfo() {
    throw new UnsupportedOperationException();
  }
}
