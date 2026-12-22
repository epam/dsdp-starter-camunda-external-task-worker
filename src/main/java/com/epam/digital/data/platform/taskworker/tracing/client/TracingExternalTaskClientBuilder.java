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

import com.epam.digital.data.platform.taskworker.config.HttpConnectionPoolProperties;
import com.epam.digital.data.platform.taskworker.variable.format.CacheableJacksonJsonDataFormat;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import java.util.Map;
import java.util.Optional;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.impl.ExternalTaskClientBuilderImpl;
import org.camunda.bpm.client.impl.RequestExecutor;
import org.camunda.bpm.client.interceptor.impl.RequestInterceptorHandler;
import org.camunda.bpm.client.spi.DataFormat;

/**
 * Enhanced external task client builder that extends Camunda's {@link ExternalTaskClientBuilderImpl}
 * with comprehensive distributed tracing, observability, and optimized JSON processing capabilities.
 *
 * <p>This builder creates external task clients with the following enhanced features:
 * <ul>
 *   <li>Distributed tracing instrumentation for all external task operations</li>
 *   <li>Micrometer observability integration for monitoring and metrics collection</li>
 *   <li>Optimized JSON data format with caching capabilities for improved performance</li>
 *   <li>B3 tracing header propagation for seamless trace context distribution</li>
 * </ul>
 *
 * <p>The builder automatically configures:
 * <ul>
 *   <li>{@link TracingTopicSubscriptionManager} for instrumented task fetching and locking</li>
 *   <li>{@link TracingRequestExecutor} for HTTP request tracing and B3 header propagation</li>
 *   <li>{@link CacheableJacksonJsonDataFormat} for optimized JSON variable processing</li>
 * </ul>
 *
 * <p>This implementation is particularly useful in distributed microservices architectures
 * where end-to-end observability and performance optimization are critical requirements.
 *
 * @see ExternalTaskClientBuilderImpl
 * @see TracingTopicSubscriptionManager
 * @see TracingRequestExecutor
 */
public class TracingExternalTaskClientBuilder extends ExternalTaskClientBuilderImpl {

  /**
   * The observation registry used for creating and managing distributed tracing observations
   * across all external task client operations.
   */
  protected final ObservationRegistry observationRegistry;

  /**
   * The cacheable JSON data format for optimized variable serialization and deserialization
   * with performance enhancements through caching mechanisms.
   */
  protected final CacheableJacksonJsonDataFormat jsonDataFormat;

  /**
   * The tracer instance used for accessing current span context and managing trace propagation
   * throughout the external task processing lifecycle.
   */
  protected final Tracer tracer;

  /** Optional HTTP connection pool settings. When all fields are {@code null}, builder defaults apply. */
  protected final HttpConnectionPoolProperties connectionPoolProperties;

  /**
   * Creates a builder with explicit connection pool settings.
   *
   * @param observationRegistry      the registry for distributed tracing observations
   * @param jsonDataFormat           the cacheable JSON data format for variable processing
   * @param tracer                   the tracer for span context access and propagation
   * @param connectionPoolProperties optional HTTP connection pool settings; when {@code null} fields,
   *                                 builder defaults apply
   */
  public TracingExternalTaskClientBuilder(
      ObservationRegistry observationRegistry,
      CacheableJacksonJsonDataFormat jsonDataFormat,
      Tracer tracer,
      HttpConnectionPoolProperties connectionPoolProperties) {
    this.observationRegistry = observationRegistry;
    this.jsonDataFormat = jsonDataFormat;
    this.tracer = tracer;
    this.connectionPoolProperties = connectionPoolProperties;
  }

  /**
   * Creates a builder with empty (all-null) connection pool properties.
   * Kept public for backward compatibility with callers that construct the builder directly.
   *
   * @param observationRegistry the registry for distributed tracing observations
   * @param jsonDataFormat      the cacheable JSON data format for variable processing
   * @param tracer              the tracer for span context access and propagation
   */
  public TracingExternalTaskClientBuilder(
      ObservationRegistry observationRegistry,
      CacheableJacksonJsonDataFormat jsonDataFormat,
      Tracer tracer) {
    this(observationRegistry, jsonDataFormat, tracer, new HttpConnectionPoolProperties());
  }

  /**
   * Initializes the topic subscription manager with distributed tracing capabilities.
   *
   * <p>This method overrides the parent implementation to create a {@link TracingTopicSubscriptionManager}
   * instead of the standard topic subscription manager. The tracing version provides:
   * <ul>
   *   <li>Instrumented task fetching and locking operations</li>
   *   <li>Metrics collection for fetched tasks grouped by topic</li>
   *   <li>High cardinality observability tags for detailed analysis</li>
   *   <li>Integration with the configured backoff strategy</li>
   * </ul>
   *
   * <p>The method preserves all standard configuration including:
   * <ul>
   *   <li>Backoff strategy configuration and optional disabling</li>
   *   <li>Auto-fetching enablement based on client configuration</li>
   *   <li>Lock duration and typed values configuration</li>
   * </ul>
   *
   * @see TracingTopicSubscriptionManager
   * @see ExternalTaskClientBuilderImpl#initTopicSubscriptionManager()
   */
  @Override
  protected void initTopicSubscriptionManager() {
    topicSubscriptionManager = new TracingTopicSubscriptionManager(engineClient, typedValues,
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
   * Initializes the engine client with distributed tracing and B3 header propagation capabilities.
   *
   * <p>This method overrides the parent implementation to create a {@link TracingRequestExecutor}
   * instead of the standard request executor. The tracing version provides:
   * <ul>
   *   <li>Comprehensive HTTP request instrumentation with observations</li>
   *   <li>Automatic B3 tracing header injection (TraceId, ParentSpanId, Sampled)</li>
   *   <li>Integration with SLF4J MDC for log correlation</li>
   *   <li>HTTP method and URI tagging for detailed request analysis</li>
   * </ul>
   *
   * <p>The method maintains all standard engine client functionality, including:
   * <ul>
   *   <li>Request interceptor chain processing</li>
   *   <li>Worker ID and task configuration</li>
   *   <li>Priority handling and ordering configuration</li>
   *   <li>Timeout and URL configuration</li>
   * </ul>
   *
   * @see TracingRequestExecutor
   * @see ExternalTaskClientBuilderImpl#initEngineClient()
   */
  @Override
  protected void initEngineClient() {
    RequestInterceptorHandler requestInterceptorHandler = new RequestInterceptorHandler(interceptors);
    httpClientBuilder.addRequestInterceptorLast(requestInterceptorHandler);
    customizeHttpClient();
    RequestExecutor requestExecutor = new TracingRequestExecutor(
        httpClientBuilder.build(), objectMapper, observationRegistry, tracer);

    engineClient = new EngineClient(workerId, maxTasks, asyncResponseTimeout, getBaseUrl(), requestExecutor,
        usePriority, orderingConfig);
  }

  /**
   * Applies {@link HttpConnectionPoolProperties} to {@code httpClientBuilder}: pool size limits when set,
   * and {@code connectionRequestTimeout} for the lease wait time when set.
   * {@code null} fields leave the Apache HttpClient defaults untouched.
   */
  protected void customizeHttpClient() {
    var maxTotal = connectionPoolProperties.getMaxTotalConnections();
    var maxPerRoute = connectionPoolProperties.getMaxConnectionsPerRoute();
    var leaseTimeout = connectionPoolProperties.getConnectionLeaseTimeout();

    if (maxTotal != null || maxPerRoute != null) {
      var connManager = PoolingHttpClientConnectionManagerBuilder.create();
      Optional.ofNullable(maxTotal).ifPresent(connManager::setMaxConnTotal);
      Optional.ofNullable(maxPerRoute).ifPresent(connManager::setMaxConnPerRoute);
      httpClientBuilder.setConnectionManager(connManager.build());
    }

    if (leaseTimeout != null) {
      httpClientBuilder.setDefaultRequestConfig(
          RequestConfig.custom()
              .setConnectionRequestTimeout(Timeout.ofMilliseconds(leaseTimeout.toMillis()))
              .build());
    }
  }

  /**
   * Configures custom data formats with optimized JSON processing capabilities.
   *
   * <p>This method extends the parent's data format lookup by replacing the default JSON
   * data format with the {@link CacheableJacksonJsonDataFormat}. This provides:
   * <ul>
   *   <li>Enhanced JSON serialization and deserialization performance</li>
   *   <li>Caching mechanisms for frequently used variable types</li>
   *   <li>Optimized memory usage for variable processing</li>
   *   <li>Improved throughput for JSON-heavy external task scenarios</li>
   * </ul>
   *
   * <p>The method preserves all existing custom data formats while specifically optimizing
   * JSON processing, which is typically the most common variable format in external task
   * implementations.
   *
   * @param dataFormats the map of data format names to data format implementations
   * @see CacheableJacksonJsonDataFormat
   * @see ExternalTaskClientBuilderImpl#lookupCustomDataFormats(Map)
   */
  @Override
  protected void lookupCustomDataFormats(Map<String, DataFormat> dataFormats) {
    super.lookupCustomDataFormats(dataFormats);
    // replace default json data format
    dataFormats.put(jsonDataFormat.getName(), jsonDataFormat);
  }

  /**
   * Returns the {@link EngineClient} that was initialized during {@link #build()}.
   *
   * <p>This accessor is used by the RabbitMQ listener infrastructure to create a
   * {@link com.epam.digital.data.platform.taskworker.tracing.client.TracingExternalTaskService}
   * that can lock, complete, and report failures without a separate
   * {@code fetchAndLock} subscription.
   *
   * @return the initialized engine client, or {@code null} if {@link #build()} has not been called yet
   */
  @Override
  public EngineClient getEngineClient() {
    return engineClient;
  }
}
