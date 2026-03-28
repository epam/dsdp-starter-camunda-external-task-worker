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

import io.opentelemetry.exporter.zipkin.ZipkinSpanExporter;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration class that provides telemetry infrastructure for distributed tracing
 * in the task worker application using OpenTelemetry and Zipkin integration.
 *
 * <p>This configuration sets up the necessary components for exporting distributed tracing
 * data to external monitoring systems, specifically configured for BPMN process tracing
 * and task worker observability in Camunda-based applications.
 *
 * <p>The configuration provides:
 * <ul>
 *   <li>Integration with Zipkin tracing backend for span collection and visualization</li>
 *   <li>Custom span exporter enhancement for BPMN-specific tracing capabilities</li>
 *   <li>Automatic configuration from Spring Boot management properties</li>
 *   <li>Support for distributed tracing across microservices boundaries</li>
 * </ul>
 *
 * <p>This telemetry configuration is particularly useful for:
 * <ul>
 *   <li>Monitoring external task processing performance and latency</li>
 *   <li>Tracking BPMN process execution flows across distributed systems</li>
 *   <li>Correlating task worker operations with business process instances</li>
 *   <li>Debugging and troubleshooting distributed process execution issues</li>
 * </ul>
 *
 * <p>The configuration integrates with the application's existing tracing infrastructure
 * and follows OpenTelemetry standards for span export and trace propagation.
 *
 * @see BpmnTracingSpanExporter
 * @see ZipkinSpanExporter
 * @see SpanExporter
 */
@Configuration
@ConditionalOnClass(ZipkinSpanExporter.class)
public class TelemetryConfiguration {

  /**
   * Creates and configures a BPMN-enhanced span exporter for distributed tracing telemetry.
   *
   * <p>This bean provides a custom span exporter that wraps the standard Zipkin span exporter
   * with BPMN-specific tracing enhancements. The {@link BpmnTracingSpanExporter} adds
   * business process context and metadata to traced spans, enabling better observability
   * for Camunda external task processing.
   *
   * <p>The span exporter configuration includes:
   * <ul>
   *   <li><strong>Zipkin Integration:</strong> Uses {@link ZipkinSpanExporter} as the underlying
   *       export mechanism for sending traces to the configured Zipkin endpoint</li>
   *   <li><strong>BPMN Enhancement:</strong> Wraps the Zipkin exporter with BPMN-specific
   *       span processing to add process instance context, task information, and business
   *       process metadata to exported spans</li>
   *   <li><strong>Endpoint Configuration:</strong> Configures the Zipkin endpoint from
   *       the {@code management.zipkin.tracing.endpoint} application property</li>
   * </ul>
   *
   * <p>The enhanced span exporter provides the following capabilities:
   * <ul>
   *   <li>Automatic correlation of spans with BPMN process instances</li>
   *   <li>Addition of business process metadata to trace spans</li>
   *   <li>Enhanced span attributes for external task processing</li>
   *   <li>Integration with existing Zipkin tracing infrastructure</li>
   * </ul>
   *
   * <p><strong>Configuration Property:</strong> The Zipkin endpoint is configured via the
   * {@code management.zipkin.tracing.endpoint} property, which should point to the
   * Zipkin collector endpoint.
   *
   * <p><strong>Note:</strong> The {@code @Param} annotation appears to be incorrectly applied
   * to this method. This annotation is typically used with Feign clients for parameter binding
   * and may not be appropriate in this context. Consider removing it if not specifically required.
   *
   * @param endpoint the Zipkin tracing endpoint URL configured via application properties
   * @return a BPMN-enhanced span exporter configured with the specified Zipkin endpoint
   * @see BpmnTracingSpanExporter
   * @see ZipkinSpanExporter#builder()
   */
  @Bean
  public SpanExporter spanExporter(@Value("${management.zipkin.tracing.endpoint}") String endpoint) {
    return new BpmnTracingSpanExporter(ZipkinSpanExporter.builder().setEndpoint(endpoint).build());
  }
}
