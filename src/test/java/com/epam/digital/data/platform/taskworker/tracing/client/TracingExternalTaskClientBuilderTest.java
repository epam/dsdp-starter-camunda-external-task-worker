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

import com.epam.digital.data.platform.taskworker.config.HttpConnectionPoolProperties;
import com.epam.digital.data.platform.taskworker.variable.format.CacheableJacksonJsonDataFormat;
import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Duration;
import org.camunda.bpm.client.impl.ExternalTaskClientImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@DisplayName("TracingExternalTaskClientBuilder Tests")
class TracingExternalTaskClientBuilderTest {

  @Mock
  private CacheableJacksonJsonDataFormat jsonDataFormat;

  @Mock
  private Tracer tracer;

  private TracingExternalTaskClientBuilder builder;

  @BeforeEach
  void setUp() {
    var observationRegistry = TestObservationRegistry.create();
    builder = new TracingExternalTaskClientBuilder(observationRegistry, jsonDataFormat, tracer);

    lenient().when(jsonDataFormat.getName()).thenReturn("application/json");
  }

  @Test
  @DisplayName("Should initialize topic subscription manager")
  void shouldInitializeTopicSubscriptionManager() {
    // given
    builder.baseUrl("http://test-engine:8080/engine-rest");
    builder.workerId("test-worker");

    // when & then
    assertDoesNotThrow(() -> {
      // This will trigger initTopicSubscriptionManager internally
      var client = (ExternalTaskClientImpl) builder.build();
      assertNotNull(client);
      assertInstanceOf(TracingTopicSubscriptionManager.class, client.getTopicSubscriptionManager());
      assertTrue(client.getTopicSubscriptionManager().isRunning());
    });
  }

  @Test
  @DisplayName("Should initialize topic subscription manager with disabled auto fetching and backoff strategy")
  void shouldInitializeTopicSubscriptionManagerWithDisabledAutoFetchingAndBackoffStrategy() {
    // given
    builder.baseUrl("http://test-engine:8080/engine-rest");
    builder.workerId("test-worker");
    builder.disableAutoFetching();
    builder.disableBackoffStrategy();

    // when & then
    assertDoesNotThrow(() -> {
      // This will trigger initTopicSubscriptionManager internally
      var client = (ExternalTaskClientImpl) builder.build();
      assertNotNull(client);
      assertInstanceOf(TracingTopicSubscriptionManager.class, client.getTopicSubscriptionManager());
      assertFalse(client.getTopicSubscriptionManager().isRunning());
    });
  }

  @Nested
  @DisplayName("Connection pool properties")
  class ConnectionPoolPropertiesTests {

    @Test
    @DisplayName("Should apply maxTotalConnections and maxConnectionsPerRoute when set")
    void shouldApplyPoolSizeLimitsWhenSet() {
      // given
      var poolProperties = new HttpConnectionPoolProperties();
      poolProperties.setMaxTotalConnections(50);
      poolProperties.setMaxConnectionsPerRoute(50);
      var poolBuilder = new TracingExternalTaskClientBuilder(
          TestObservationRegistry.create(), jsonDataFormat, tracer, poolProperties);
      poolBuilder.baseUrl("http://test-engine:8080/engine-rest");
      poolBuilder.workerId("test-worker");

      // when & then
      assertDoesNotThrow(() -> {
        var client = (ExternalTaskClientImpl) poolBuilder.build();
        assertNotNull(client);
      });
    }

    @Test
    @DisplayName("Should apply connectionLeaseTimeout when set")
    void shouldApplyConnectionLeaseTimeoutWhenSet() {
      // given
      var poolProperties = new HttpConnectionPoolProperties();
      poolProperties.setConnectionLeaseTimeout(Duration.ofMillis(500));
      var poolBuilder = new TracingExternalTaskClientBuilder(
          TestObservationRegistry.create(), jsonDataFormat, tracer, poolProperties);
      poolBuilder.baseUrl("http://test-engine:8080/engine-rest");
      poolBuilder.workerId("test-worker");

      // when & then
      assertDoesNotThrow(() -> {
        var client = (ExternalTaskClientImpl) poolBuilder.build();
        assertNotNull(client);
      });
    }

    @Test
    @DisplayName("Should build successfully when all pool properties are null")
    void shouldBuildSuccessfullyWhenAllPoolPropertiesAreNull() {
      // given
      var poolBuilder = new TracingExternalTaskClientBuilder(
          TestObservationRegistry.create(), jsonDataFormat, tracer);
      poolBuilder.baseUrl("http://test-engine:8080/engine-rest");
      poolBuilder.workerId("test-worker");

      // when & then
      assertDoesNotThrow(() -> {
        var client = (ExternalTaskClientImpl) poolBuilder.build();
        assertNotNull(client);
      });
    }
  }
}