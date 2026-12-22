/*
 * Copyright 2026 EPAM Systems.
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

import com.epam.digital.data.platform.taskworker.async.AbstractAsyncExternalTaskHandler;
import com.epam.digital.data.platform.taskworker.config.HttpConnectionPoolProperties;
import com.epam.digital.data.platform.taskworker.variable.format.CacheableJacksonJsonDataFormat;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import org.camunda.bpm.client.ExternalTaskClientBuilder;
import org.camunda.bpm.client.spring.boot.starter.ClientProperties;
import org.camunda.bpm.client.spring.impl.subscription.SubscriptionPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring Boot configuration class that provides distributed tracing infrastructure
 * for Camunda external task clients and related components.
 *
 * <p>This configuration class automatically sets up the necessary beans for enabling
 * comprehensive distributed tracing and observability in Camunda external task processing.
 * It integrates with Spring Boot's configuration mechanism to provide seamless
 * tracing capabilities without requiring explicit configuration from application developers.
 *
 * <p>Key components configured by this class:
 * <ul>
 *   <li>{@link TracingExternalTaskClientBuilder} - Creates external task clients with tracing</li>
 *   <li>{@link SubscriptionPostProcessor} - Processes topic subscriptions with tracing variables</li>
 * </ul>
 *
 * <p>The configuration provides:
 * <ul>
 *   <li>Automatic tracing instrumentation for external task operations</li>
 *   <li>B3 tracing header propagation across service boundaries</li>
 *   <li>Metrics collection for task processing patterns</li>
 *   <li>Optimized JSON variable processing with caching</li>
 *   <li>Integration with existing Spring Boot observability infrastructure</li>
 * </ul>
 *
 * <p>This configuration is conditionally applied and respects existing bean definitions,
 * allowing for customization and override when needed. It enables Camunda client properties
 * configuration through standard Spring Boot property binding mechanisms.
 *
 * @see TracingExternalTaskClientBuilder
 * @see TracingSpringTopicSubscription
 * @see ClientProperties
 */
@Configuration
@EnableConfigurationProperties({ClientProperties.class})
public class TracingClientConfiguration {

  /**
   * Creates a tracing-enabled external task client builder with comprehensive observability features.
   *
   * <p>This bean provides a {@link TracingExternalTaskClientBuilder} that extends the standard
   * Camunda client builder with distributed tracing capabilities. The builder is configured
   * with all necessary observability infrastructure components.
   *
   * <p>The builder includes:
   * <ul>
   *   <li><strong>Observation Registry:</strong> For creating and managing distributed tracing observations</li>
   *   <li><strong>Cacheable JSON Data Format:</strong> For optimized variable serialization with caching</li>
   *   <li><strong>Tracer:</strong> For accessing current span context and trace propagation</li>
   * </ul>
   *
   * <p><strong>Conditional Creation:</strong> This bean is only created when both of the following
   * conditions are met:
   * <ul>
   *   <li>No existing {@link ExternalTaskClientBuilder} bean is present in the application context</li>
   *   <li>No {@link AbstractAsyncExternalTaskHandler} bean is present in the application context</li>
   * </ul>
   *
   * <p>This conditional logic ensures that:
   * <ul>
   *   <li>Custom client builder configurations take precedence</li>
   *   <li>Async task handler configurations are respected</li>
   *   <li>The tracing builder is only provided as a default enhancement</li>
   * </ul>
   *
   * <p>The resulting builder creates external task clients with:
   * <ul>
   *   <li>HTTP request tracing with B3 header propagation</li>
   *   <li>Task lifecycle instrumentation (complete, failure, BPMN errors)</li>
   *   <li>Fetch and lock operation monitoring with metrics</li>
   *   <li>High and low cardinality observability tags for analysis</li>
   * </ul>
   *
   * @param observationRegistry      the Micrometer observation registry for tracing management
   * @param cacheableJsonDataFormat  the optimized JSON data format with caching capabilities
   * @param tracer                   the Micrometer tracer for span context access and propagation
   * @param connectionPoolProperties optional HTTP connection pool settings; when {@code null} fields,
   *                                 builder defaults apply
   * @return a tracing-enabled external task client builder
   * @see TracingExternalTaskClientBuilder
   */
  @Bean
  @ConditionalOnMissingBean({ExternalTaskClientBuilder.class, AbstractAsyncExternalTaskHandler.class})
  public TracingExternalTaskClientBuilder tracingExternalTaskClientBuilder(
      ObservationRegistry observationRegistry,
      CacheableJacksonJsonDataFormat cacheableJsonDataFormat,
      Tracer tracer,
      HttpConnectionPoolProperties connectionPoolProperties) {
    return new TracingExternalTaskClientBuilder(
        observationRegistry, cacheableJsonDataFormat, tracer, connectionPoolProperties);
  }

  /**
   * Creates a subscription post-processor that enhances topic subscriptions with tracing variables.
   *
   * <p>This bean configures a {@link SubscriptionPostProcessor} that automatically processes
   * all topic subscriptions to use {@link TracingSpringTopicSubscription} instances instead
   * of the standard subscription implementation.
   *
   * <p>The post-processor ensures that:
   * <ul>
   *   <li>All topic subscriptions automatically include distributed tracing variables</li>
   *   <li>Trace context propagation is maintained across external task boundaries</li>
   *   <li>External task workers can continue existing trace contexts</li>
   *   <li>End-to-end observability is preserved in distributed processing scenarios</li>
   * </ul>
   *
   * <p>Specifically, the processor modifies subscriptions to include:
   * <ul>
   *   <li>{@code X-TRACING-TRACE-ID} - For trace correlation across services</li>
   *   <li>{@code X-TRACING-SPAN-ID} - For detailed operation tracking</li>
   * </ul>
   *
   * <p><strong>Static Bean:</strong> This method is declared as static to ensure it can be
   * processed early in the Spring container lifecycle, before other subscription-related
   * beans are created. This timing is crucial for proper subscription post-processing.
   *
   * <p>The post-processor operates transparently, requiring no changes to existing
   * subscription configurations while adding comprehensive tracing support.
   *
   * @return a subscription post-processor configured for tracing variable enhancement
   * @see SubscriptionPostProcessor
   * @see TracingSpringTopicSubscription
   */
  @Bean
  public static SubscriptionPostProcessor subscriptionPostprocessor() {
    return new SubscriptionPostProcessor(TracingSpringTopicSubscription.class);
  }
}
