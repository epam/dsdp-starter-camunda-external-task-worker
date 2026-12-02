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

package com.epam.digital.data.platform.taskworker.async;

import com.epam.digital.data.platform.taskworker.config.TaskExecutorProperties;
import com.epam.digital.data.platform.taskworker.tracing.client.TracingExternalTaskClientBuilder;
import com.epam.digital.data.platform.taskworker.tracing.client.TracingRequestExecutor;
import com.epam.digital.data.platform.taskworker.variable.format.CacheableJacksonJsonDataFormat;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.camunda.bpm.client.interceptor.impl.RequestInterceptorHandler;
import org.jspecify.annotations.NonNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ApplicationEventPublisherAware;

/**
 * Enhanced external task client builder that extends {@link TracingExternalTaskClientBuilder}
 * with asynchronous processing capabilities and Spring application event integration.
 *
 * <p>This builder creates external task clients optimized for high-throughput asynchronous
 * processing scenarios with the following enhancements:
 * <ul>
 *   <li>Configurable HTTP connection pooling based on thread pool size</li>
 *   <li>Asynchronous topic subscription management</li>
 *   <li>Spring application event publishing for task lifecycle events</li>
 *   <li>Integration with task executor properties for resource optimization</li>
 * </ul>
 *
 * <p>The builder automatically configures HTTP connection pools to match the expected
 * concurrency level based on the task executor configuration, ensuring optimal
 * resource utilization and preventing connection starvation.
 *
 * <p>Components created by this builder:
 * <ul>
 *   <li>{@link AsyncEngineClient} - Engine client with event publishing capabilities</li>
 *   <li>{@link AsyncTopicSubscriptionManager} - Subscription manager for async processing</li>
 *   <li>Optimized HTTP connection pooling based on thread pool configuration</li>
 * </ul>
 *
 * @see TracingExternalTaskClientBuilder
 * @see AsyncEngineClient
 * @see AsyncTopicSubscriptionManager
 */
public class AsyncExternalTaskClientBuilder extends TracingExternalTaskClientBuilder
    implements ApplicationEventPublisherAware {

  /**
   * Configuration properties for the task executor thread pool, used for optimizing
   * HTTP connection pool sizing and resource allocation.
   */
  private final TaskExecutorProperties taskExecutorProperties;

  /**
   * Spring application event publisher for broadcasting task lifecycle events.
   * Set through the {@link ApplicationEventPublisherAware} interface.
   */
  private ApplicationEventPublisher applicationEventPublisher;

  /**
   * Creates a new async external task client builder with the specified configuration.
   *
   * @param observationRegistry    the registry for distributed tracing observations
   * @param jsonDataFormat         the cacheable JSON data format for variable processing
   * @param tracer                 the tracer for span context access and propagation
   * @param taskExecutorProperties the task executor configuration for resource optimization
   */
  public AsyncExternalTaskClientBuilder(
      ObservationRegistry observationRegistry,
      CacheableJacksonJsonDataFormat jsonDataFormat,
      Tracer tracer,
      TaskExecutorProperties taskExecutorProperties) {
    super(observationRegistry, jsonDataFormat, tracer);
    this.taskExecutorProperties = taskExecutorProperties;
  }

  /**
   * Initializes the topic subscription manager with asynchronous processing capabilities.
   *
   * <p>This method overrides the parent implementation to create an {@link AsyncTopicSubscriptionManager}
   * instead of the standard tracing version. The async subscription manager is configured
   * with the async engine client and maintains all tracing and observability features
   * while adding asynchronous processing support.
   *
   * <p>The subscription manager is configured with:
   * <ul>
   *   <li>The async engine client for event-driven task processing</li>
   *   <li>Standard backoff strategy and auto-fetching configuration</li>
   *   <li>Distributed tracing through the observation registry</li>
   * </ul>
   */
  @Override
  protected void initTopicSubscriptionManager() {
    topicSubscriptionManager = new AsyncTopicSubscriptionManager((AsyncEngineClient) engineClient, typedValues,
        lockDuration, observationRegistry);
    topicSubscriptionManager.setBackoffStrategy(getBackoffStrategy());

    if (isBackoffStrategyDisabled) {
      topicSubscriptionManager.disableBackoffStrategy();
    }

    if (isAutoFetchingEnabled()) {
      topicSubscriptionManager.start();
    }
  }

  /**
   * Initializes the engine client with optimized HTTP connection pooling and async capabilities.
   *
   * <p>This method extends the parent implementation by:
   * <ul>
   *   <li>Configuring HTTP connection pool size based on task executor thread pool configuration</li>
   *   <li>Creating an {@link AsyncEngineClient} with application event publishing capabilities</li>
   *   <li>Maintaining all tracing and interceptor functionality from the parent class</li>
   * </ul>
   *
   * <p><strong>Connection Pool Optimization:</strong>
   * <p>The HTTP connection pool is sized as {@code maxPoolSize + 1} to account for:
   * <ul>
   *   <li>One connection per thread in the task executor pool</li>
   *   <li>One additional connection for the topic subscription manager</li>
   * </ul>
   *
   * <p>This prevents connection starvation and ensures optimal performance under
   * high concurrency scenarios.
   */
  @Override
  protected void initEngineClient() {
    RequestInterceptorHandler requestInterceptorHandler = new RequestInterceptorHandler(interceptors);

    // setMaxConnections as task-executor-max-pool-size + 1 for TopicSubscriptionManager
    var connManager = PoolingHttpClientConnectionManagerBuilder.create()
        .setMaxConnPerRoute(taskExecutorProperties.getMaxPoolSize() + 1)
        .setMaxConnTotal(taskExecutorProperties.getMaxPoolSize() + 1)
        .build();
    httpClientBuilder.setConnectionManager(connManager);

    httpClientBuilder.addRequestInterceptorLast(requestInterceptorHandler);
    var requestExecutor = new TracingRequestExecutor(
        httpClientBuilder.build(), objectMapper, observationRegistry, tracer);

    engineClient = new AsyncEngineClient(workerId, maxTasks, asyncResponseTimeout, getBaseUrl(), requestExecutor,
        usePriority, orderingConfig);
    ((AsyncEngineClient) engineClient).setApplicationEventPublisher(applicationEventPublisher);
  }

  /**
   * Sets the Spring application event publisher for broadcasting task lifecycle events.
   *
   * <p>This method is called automatically by the Spring framework during bean
   * initialization to provide access to the application event publishing infrastructure.
   * The publisher is used by the {@link AsyncEngineClient} to broadcast completion
   * events and other task lifecycle notifications.
   *
   * @param applicationEventPublisher the Spring application event publisher
   */
  @Override
  public void setApplicationEventPublisher(@NonNull ApplicationEventPublisher applicationEventPublisher) {
    this.applicationEventPublisher = applicationEventPublisher;
  }
}
