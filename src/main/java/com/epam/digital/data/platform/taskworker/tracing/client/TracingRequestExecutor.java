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
package com.epam.digital.data.platform.taskworker.tracing.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.camunda.bpm.client.impl.RequestDto;
import org.camunda.bpm.client.impl.RequestExecutor;
import org.slf4j.MDC;

/**
 * Enhanced HTTP request executor that extends Camunda's {@link RequestExecutor} with
 * distributed tracing and observability capabilities using Micrometer and B3 tracing propagation.
 *
 * <p>This class provides comprehensive observability for HTTP requests made by Camunda external
 * task clients to the process engine. It instruments all HTTP requests with distributed tracing
 * observations and automatically propagates trace context using B3 tracing headers.
 *
 * <p>Key features include:
 * <ul>
 *   <li>Automatic creation of tracing observations for all HTTP requests</li>
 *   <li>B3 tracing header propagation (TraceId, ParentSpanId, Sampled)</li>
 *   <li>HTTP method and URI tagging for detailed request analysis</li>
 *   <li>Integration with SLF4J MDC for correlation with application logs</li>
 * </ul>
 *
 * <p>The B3 tracing headers enable seamless trace context propagation across service
 * boundaries, allowing for end-to-end observability in distributed Camunda deployments.
 *
 * @see RequestExecutor
 */
public class TracingRequestExecutor extends RequestExecutor {

  /**
   * The observation registry used for creating and managing distributed tracing observations.
   */
  private final ObservationRegistry observationRegistry;

  /**
   * The tracer instance used for accessing current span context and tracing information.
   */
  private final Tracer tracer;

  /**
   * Constructs a new TracingRequestExecutor with distributed tracing capabilities.
   *
   * @param httpClient          the Apache HttpClient instance for executing HTTP requests
   * @param objectMapper        the Jackson ObjectMapper for JSON serialization/deserialization
   * @param observationRegistry the registry for managing distributed tracing observations
   * @param tracer              the tracer instance for accessing current span context
   */
  public TracingRequestExecutor(
      HttpClient httpClient,
      ObjectMapper objectMapper,
      ObservationRegistry observationRegistry,
      Tracer tracer) {
    super(httpClient, objectMapper);
    this.observationRegistry = observationRegistry;
    this.tracer = tracer;
  }

  /**
   * Executes HTTP requests with distributed tracing instrumentation and B3 header propagation.
   *
   * <p>This method wraps the parent's HTTP request execution with comprehensive observability:
   * <ul>
   *   <li>Creates a tracing observation with the name "camunda.engine.http.request"</li>
   *   <li>Adds low cardinality tags (http.method) for efficient querying</li>
   *   <li>Adds high cardinality tags (http.uri) for detailed request analysis</li>
   *   <li>Propagates B3 tracing headers from the current span context</li>
   *   <li>Integrates with SLF4J MDC for trace correlation in logs</li>
   * </ul>
   *
   * <p>The B3 tracing headers added include:
   * <ul>
   *   <li>{@code X-B3-TraceId} - The trace identifier from MDC</li>
   *   <li>{@code X-B3-ParentSpanId} - The parent span identifier from MDC</li>
   *   <li>{@code X-B3-Sampled} - Sampling decision (1 if sampled, 0 if not)</li>
   * </ul>
   *
   * @param <T>           the type of the expected response object
   * @param httpRequest   the HTTP request to execute
   * @param responseClass the class type for response deserialization
   * @return the deserialized response object of type T
   * @throws RuntimeException if the HTTP request execution fails
   * @see RequestExecutor#executeRequest(ClassicHttpRequest, Class)
   */
  @Override
  protected <T> T executeRequest(ClassicHttpRequest httpRequest, Class<T> responseClass) {
    var observationName = "camunda.engine.http.request";

    return Observation.createNotStarted(observationName, observationRegistry)
        .lowCardinalityKeyValue("http.method", httpRequest.getMethod())
        .highCardinalityKeyValue("http.uri", httpRequest.getRequestUri())
        .observe(() -> {
          var currentSpan = tracer.currentSpan();
          httpRequest.addHeader("X-B3-TraceId", MDC.get("traceId"));
          httpRequest.addHeader("X-B3-ParentSpanId", MDC.get("spanId"));
          httpRequest.addHeader("X-B3-Sampled",
              currentSpan == null || Boolean.FALSE.equals(currentSpan.context().sampled()) ? "0" : "1");
          return super.executeRequest(httpRequest, responseClass);
        });
  }

  /**
   * Executes POST requests with enhanced public visibility for external access.
   *
   * <p>This method overrides the parent's implementation with increased visibility from
   * {@code protected} to {@code public}, allowing external components to directly invoke
   * POST requests while benefiting from the distributed tracing instrumentation.
   */
  @Override
  public <T> T postRequest(String resourceUrl, RequestDto requestDto, Class<T> responseClass) {
    return super.postRequest(resourceUrl, requestDto, responseClass);
  }
}
