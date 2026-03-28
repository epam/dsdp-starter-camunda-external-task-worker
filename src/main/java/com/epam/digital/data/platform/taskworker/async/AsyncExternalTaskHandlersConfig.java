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
import com.epam.digital.data.platform.taskworker.variable.format.CacheableJacksonJsonDataFormat;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import org.camunda.bpm.client.ExternalTaskClientBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Spring Boot configuration for asynchronous external task processing infrastructure.
 *
 * <p>This configuration class provides the necessary beans for enabling high-throughput
 * asynchronous external task processing when async task handlers are present in the
 * application context. It automatically configures the async-optimized client builder
 * with intelligent thread pool management and event-driven task processing.
 *
 * <p>The configuration is conditionally activated when at least one
 * {@link AbstractAsyncExternalTaskHandler} bean is present, ensuring that async
 * infrastructure is only created when actually needed.
 *
 * <p>Key components provided:
 * <ul>
 *   <li>{@link AsyncExternalTaskClientBuilder} - Creates clients optimized for async processing</li>
 *   <li>HTTP connection pool optimization based on thread pool configuration</li>
 *   <li>Event-driven task completion handling and dynamic task fetching</li>
 *   <li>Capacity-aware task acquisition to prevent thread pool saturation</li>
 * </ul>
 *
 * @see AbstractAsyncExternalTaskHandler
 * @see AsyncExternalTaskClientBuilder
 * @see TaskExecutorProperties
 */
@Configuration
@ConditionalOnBean(AbstractAsyncExternalTaskHandler.class)
public class AsyncExternalTaskHandlersConfig {

  /**
   * Creates an asynchronous external task client builder with optimized configuration.
   *
   * <p>This bean provides an {@link AsyncExternalTaskClientBuilder} that creates
   * external task clients optimized for high-throughput asynchronous processing.
   * The builder is marked as {@code @Primary} to take precedence over the standard
   * tracing builder when async handlers are present.
   *
   * <p>The async client builder provides:
   * <ul>
   *   <li><strong>Connection Pool Optimization:</strong> HTTP connections sized based on thread pool capacity</li>
   *   <li><strong>Event Integration:</strong> Spring application event publishing for task lifecycle events</li>
   *   <li><strong>Capacity Management:</strong> Intelligent task fetching based on available processing capacity</li>
   *   <li><strong>Distributed Tracing:</strong> Full observability with async-aware span correlation</li>
   * </ul>
   *
   * <p><strong>Conditional Creation:</strong> This bean is only created when:
   * <ul>
   *   <li>At least one {@link AbstractAsyncExternalTaskHandler} is present (class-level condition)</li>
   *   <li>No existing {@link ExternalTaskClientBuilder} bean is already defined</li>
   * </ul>
   *
   * <p>This ensures that async infrastructure is automatically enabled when needed
   * while allowing for custom builder configurations when explicitly provided.
   *
   * @param observationRegistry    the registry for distributed tracing observations
   * @param jsonDataFormat         the cacheable JSON data format for optimized variable processing
   * @param tracer                 the tracer for span context access and distributed trace propagation
   * @param taskExecutorProperties the thread pool configuration for connection optimization
   * @return an async-optimized external task client builder
   * @see AsyncExternalTaskClientBuilder
   */
  @Bean
  @Primary
  @ConditionalOnMissingBean(ExternalTaskClientBuilder.class)
  public ExternalTaskClientBuilder externalTaskClientBuilder(
      ObservationRegistry observationRegistry,
      CacheableJacksonJsonDataFormat jsonDataFormat,
      Tracer tracer,
      TaskExecutorProperties taskExecutorProperties) {
    return new AsyncExternalTaskClientBuilder(observationRegistry, jsonDataFormat, tracer, taskExecutorProperties);
  }
}
