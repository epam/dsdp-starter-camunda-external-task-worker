package com.epam.digital.data.platform.taskworker.async;

import com.epam.digital.data.platform.taskworker.config.TaskExecutorProperties;
import com.epam.digital.data.platform.taskworker.variable.format.CacheableJacksonJsonDataFormat;
import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.tracing.Tracer;
import org.camunda.bpm.client.impl.ExternalTaskClientImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@DisplayName("AsyncExternalTaskClientBuilder Tests")
class AsyncExternalTaskClientBuilderTest {

  @Mock
  private CacheableJacksonJsonDataFormat jsonDataFormat;

  @Mock
  private Tracer tracer;

  @Mock
  private ApplicationEventPublisher applicationEventPublisher;

  private AsyncExternalTaskClientBuilder builder;

  @BeforeEach
  void setUp() {
    var observationRegistry = TestObservationRegistry.create();
    var taskExecutorProperties = createTaskExecutorProperties();
    builder = new AsyncExternalTaskClientBuilder(
        observationRegistry, jsonDataFormat, tracer, taskExecutorProperties);

    lenient().when(jsonDataFormat.getName()).thenReturn("application/json");
  }

  @Test
  @DisplayName("Should initialize topic subscription manager")
  void shouldInitializeTopicSubscriptionManager() {
    // given
    builder.setApplicationEventPublisher(applicationEventPublisher);
    builder.baseUrl("http://test-engine:8080/engine-rest");
    builder.workerId("test-worker");

    // when & then
    assertDoesNotThrow(() -> {
      // This will trigger initTopicSubscriptionManager internally
      var client = (ExternalTaskClientImpl) builder.build();
      assertNotNull(client);
      assertInstanceOf(AsyncTopicSubscriptionManager.class, client.getTopicSubscriptionManager());
      assertTrue(client.getTopicSubscriptionManager().isRunning());
    });
  }

  @Test
  @DisplayName("Should initialize topic subscription manager with disabled auto fetching and backoff strategy")
  void shouldInitializeTopicSubscriptionManagerWithDisabledAutoFetchingAndBackoffStrategy() {
    // given
    builder.setApplicationEventPublisher(applicationEventPublisher);
    builder.baseUrl("http://test-engine:8080/engine-rest");
    builder.workerId("test-worker");
    builder.disableAutoFetching();
    builder.disableBackoffStrategy();

    // when & then
    assertDoesNotThrow(() -> {
      // This will trigger initTopicSubscriptionManager internally
      var client = (ExternalTaskClientImpl) builder.build();
      assertNotNull(client);
      assertInstanceOf(AsyncTopicSubscriptionManager.class, client.getTopicSubscriptionManager());
      assertFalse(client.getTopicSubscriptionManager().isRunning());
    });
  }

  private TaskExecutorProperties createTaskExecutorProperties() {
    TaskExecutorProperties properties = new TaskExecutorProperties();
    properties.setMaxPoolSize(10);
    properties.setCorePoolSize(5);
    properties.setQueueCapacity(25);
    return properties;
  }
}