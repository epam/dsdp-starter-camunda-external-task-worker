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
package com.epam.digital.data.platform.taskworker.tracing.client;

import lombok.RequiredArgsConstructor;
import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.ExternalTaskClientBuilder;
import org.camunda.bpm.client.spring.boot.starter.impl.PropertiesAwareClientFactory;
import org.springframework.context.ApplicationContext;

/**
 * Enhanced external task client factory that extends Camunda's {@link PropertiesAwareClientFactory}
 * to create external task clients with distributed tracing and observability capabilities.
 *
 * <p>This factory leverages a custom {@link TracingExternalTaskClientBuilder} to produce
 * external task clients that are instrumented with comprehensive distributed tracing features.
 * The factory maintains full compatibility with Camunda Spring Boot configuration properties
 * while enhancing the client with observability capabilities.
 *
 * <p>Key features provided by the factory:
 * <ul>
 *   <li>Automatic configuration from Spring Boot external task properties</li>
 *   <li>Integration with distributed tracing infrastructure</li>
 *   <li>Support for all standard Camunda client configuration options</li>
 *   <li>Request interceptor chain integration</li>
 *   <li>Backoff strategy and auto-fetching configuration</li>
 * </ul>
 *
 * <p>The factory creates clients that include:
 * <ul>
 *   <li>Instrumented HTTP request execution with B3 header propagation</li>
 *   <li>Traced external task lifecycle operations (complete, failure, BPMN errors)</li>
 *   <li>Metrics collection for task fetching and processing</li>
 *   <li>Optimized JSON variable processing with caching</li>
 * </ul>
 *
 * <p>Configuration is driven by standard Camunda Spring Boot properties, ensuring
 * seamless integration with existing Spring Boot applications while adding observability
 * features transparently.
 *
 * @author EPAM Systems
 * @see PropertiesAwareClientFactory
 * @see TracingExternalTaskClientBuilder
 * @since 2024
 */
@RequiredArgsConstructor
public class TracingClientFactory extends PropertiesAwareClientFactory {

  protected final ApplicationContext applicationContext;

  /**
   * The external task client builder that provides distributed tracing capabilities.
   * This builder is expected to be a {@link TracingExternalTaskClientBuilder} instance
   * configured with the necessary observability infrastructure.
   */
  protected ExternalTaskClientBuilder clientBuilder;

  @Override
  public void afterPropertiesSet() throws Exception {
    this.clientBuilder = applicationContext.getBean(ExternalTaskClientBuilder.class);
    super.afterPropertiesSet();
  }

  /**
   * Creates and configures an external task client with distributed tracing capabilities
   * based on Spring Boot configuration properties.
   *
   * <p>This method applies all standard Camunda external task client configurations
   * from the application properties while leveraging the injected tracing-enabled
   * client builder. The configuration process includes:
   *
   * <p><strong>Connection Configuration:</strong>
   * <ul>
   *   <li>Base URL resolution for the Camunda engine endpoint</li>
   *   <li>Worker ID assignment for task identification and routing</li>
   * </ul>
   *
   * <p><strong>Performance Configuration:</strong>
   * <ul>
   *   <li>Maximum tasks per fetch operation for throughput optimization</li>
   *   <li>Lock duration for task processing time management</li>
   *   <li>Async response timeout for HTTP request handling</li>
   * </ul>
   *
   * <p><strong>Behavior Configuration:</strong>
   * <ul>
   *   <li>Priority-based task fetching enablement</li>
   *   <li>Auto-fetching behavior control</li>
   *   <li>Backoff strategy configuration for retry handling</li>
   * </ul>
   *
   * <p><strong>Data Format Configuration:</strong>
   * <ul>
   *   <li>Default serialization format for variable processing</li>
   *   <li>Date format specification for temporal data handling</li>
   * </ul>
   *
   * <p><strong>Request Processing:</strong>
   * <ul>
   *   <li>Request interceptor chain integration for cross-cutting concerns</li>
   *   <li>Custom backoff strategy application if configured</li>
   * </ul>
   *
   * <p>All configuration values support Spring property resolution, enabling environment-specific
   * configuration through property placeholders and SpEL expressions.
   *
   * <p>The resulting client includes all distributed tracing enhancements provided by the
   * {@link TracingExternalTaskClientBuilder}, including HTTP request tracing, task lifecycle
   * instrumentation, and metrics collection, while maintaining full compatibility with
   * standard Camunda external task client APIs.
   *
   * @return a fully configured external task client with distributed tracing capabilities
   * @throws IllegalStateException if required, configuration properties are missing or invalid
   * @see PropertiesAwareClientFactory#getObject()
   * @see TracingExternalTaskClientBuilder#build()
   */
  @Override
  public ExternalTaskClient getObject() {
    configureBaseUrl();
    configureWorkerId();
    addClientRequestInterceptors(clientBuilder);
    configureMaxTasks();
    configureUsePriority();
    configureDefaultSerializationFormat();
    configureDateFormat();
    configureAsyncResponseTimeout();
    configureLockDuration();
    configureDisableAutoFetching();
    configureDisableBackoffStrategy();
    configureBackoffStrategy();
    return clientBuilder.build();
  }

  private void configureBaseUrl() {
    if (clientConfiguration.getBaseUrl() != null) {
      clientBuilder.baseUrl(resolve(clientConfiguration.getBaseUrl()));
    }
  }

  private void configureWorkerId() {
    if (clientConfiguration.getWorkerId() != null) {
      clientBuilder.workerId(resolve(clientConfiguration.getWorkerId()));
    }
  }

  private void configureMaxTasks() {
    if (clientConfiguration.getMaxTasks() != null) {
      clientBuilder.maxTasks(clientConfiguration.getMaxTasks());
    }
  }

  private void configureUsePriority() {
    if (clientConfiguration.getUsePriority() != null && !clientConfiguration.getUsePriority()) {
      clientBuilder.usePriority(false);
    }
  }

  private void configureDefaultSerializationFormat() {
    if (clientConfiguration.getDefaultSerializationFormat() != null) {
      clientBuilder.defaultSerializationFormat(resolve(clientConfiguration.getDefaultSerializationFormat()));
    }
  }

  private void configureDateFormat() {
    if (clientConfiguration.getDateFormat() != null) {
      clientBuilder.dateFormat(resolve(clientConfiguration.getDateFormat()));
    }
  }


  private void configureAsyncResponseTimeout() {
    if (clientConfiguration.getAsyncResponseTimeout() != null) {
      clientBuilder.asyncResponseTimeout(clientConfiguration.getAsyncResponseTimeout());
    }
  }

  private void configureLockDuration() {
    if (clientConfiguration.getLockDuration() != null) {
      clientBuilder.lockDuration(clientConfiguration.getLockDuration());
    }
  }

  private void configureDisableAutoFetching() {
    if (clientConfiguration.getDisableAutoFetching() != null &&
        clientConfiguration.getDisableAutoFetching()) {
      clientBuilder.disableAutoFetching();
    }
  }

  private void configureDisableBackoffStrategy() {
    if (clientConfiguration.getDisableBackoffStrategy() != null &&
        clientConfiguration.getDisableBackoffStrategy()) {
      clientBuilder.disableBackoffStrategy();
    }
  }

  private void configureBackoffStrategy() {
    if (backoffStrategy != null) {
      clientBuilder.backoffStrategy(backoffStrategy);
    }
  }
}
