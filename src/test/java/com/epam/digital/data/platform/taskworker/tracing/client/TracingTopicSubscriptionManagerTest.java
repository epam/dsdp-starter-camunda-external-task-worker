package com.epam.digital.data.platform.taskworker.tracing.client;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.observation.tck.TestObservationRegistryAssert;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.impl.ExternalTaskImpl;
import org.camunda.bpm.client.topic.impl.dto.FetchAndLockResponseDto;
import org.camunda.bpm.client.topic.impl.dto.TopicRequestDto;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TracingTopicSubscriptionManager Tests")
class TracingTopicSubscriptionManagerTest {

  @Mock
  private EngineClient engineClient;

  @Mock
  private TypedValues typedValues;

  private TestObservationRegistry observationRegistry;
  private TracingTopicSubscriptionManager subscriptionManager;
  private SimpleMeterRegistry meterRegistry;
  private final long clientLockDuration = 30000L;

  @BeforeEach
  void setUp() {
    observationRegistry = TestObservationRegistry.create();
    meterRegistry = new SimpleMeterRegistry();
    Metrics.addRegistry(meterRegistry);

    subscriptionManager = new TracingTopicSubscriptionManager(
        engineClient, typedValues, clientLockDuration, observationRegistry);
  }

  @AfterEach
  void tearDown() {
    Metrics.removeRegistry(meterRegistry);
    Metrics.globalRegistry.clear();
  }

  @Nested
  @DisplayName("Acquire Tests")
  class AcquireTests {

    @Test
    @DisplayName("Should acquire tasks with observation instrumentation")
    void shouldAcquireTasksWithObservationInstrumentation() {
      // given

      // when
      invokeProtectedAcquire(subscriptionManager);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.fetch.and.lock.hops")
          .that()
          .hasBeenStarted()
          .hasBeenStopped();
    }
  }

  @Nested
  @DisplayName("Fetch and Lock Tests")
  class FetchAndLockTests {

    @Test
    @DisplayName("Should fetch and lock with observation and metrics")
    void shouldFetchAndLockWithObservationAndMetrics() {
      // given
      var topicRequest1 = mock(TopicRequestDto.class);
      var topicRequest2 = mock(TopicRequestDto.class);
      var externalTask1 = mock(ExternalTaskImpl.class);
      var externalTask2 = mock(ExternalTaskImpl.class);
      var externalTask3 = mock(ExternalTaskImpl.class);
      when(externalTask1.getTopicName()).thenReturn("topic1");
      when(externalTask2.getTopicName()).thenReturn("topic1");
      when(externalTask3.getTopicName()).thenReturn("topic2");

      List<TopicRequestDto> subscriptions = List.of(topicRequest1, topicRequest2);
      List<ExternalTask> tasks = List.of(externalTask1, externalTask2, externalTask3);

      when(engineClient.fetchAndLock(subscriptions)).thenReturn(tasks);

      // when
      invokeProtectedFetchAndLock(subscriptionManager, subscriptions);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.fetch.and.lock.requests")
          .that()
          .hasHighCardinalityKeyValue("camunda.bpm.worker.fetched.tasks", "3")
          .hasBeenStarted()
          .hasBeenStopped();

      // Verify metrics
      Counter topic1Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic1")
          .counter();
      assertEquals(2.0, topic1Counter.count());

      Counter topic2Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic2")
          .counter();
      assertEquals(1.0, topic2Counter.count());
    }

    @Test
    @DisplayName("Should handle empty task response")
    void shouldHandleEmptyTaskResponse() {
      // given
      var topicRequest = mock(TopicRequestDto.class);

      List<TopicRequestDto> subscriptions = List.of(topicRequest);

      when(engineClient.fetchAndLock(subscriptions)).thenReturn(List.of());

      // when
      invokeProtectedFetchAndLock(subscriptionManager, subscriptions);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.fetch.and.lock.requests")
          .that()
          .hasHighCardinalityKeyValue("camunda.bpm.worker.fetched.tasks", "0");

      // Verify no metrics were registered for empty response
      assertTrue(meterRegistry.getMeters().isEmpty());
    }

    @Test
    @DisplayName("Should handle single topic with multiple tasks")
    void shouldHandleSingleTopicWithMultipleTasks() {
      // given
      var topicRequest = mock(TopicRequestDto.class);
      var externalTask1 = mock(ExternalTaskImpl.class);
      var externalTask2 = mock(ExternalTaskImpl.class);
      var externalTask3 = mock(ExternalTaskImpl.class);
      when(externalTask1.getTopicName()).thenReturn("topic1");
      when(externalTask2.getTopicName()).thenReturn("topic1");
      when(externalTask3.getTopicName()).thenReturn("topic1");

      List<TopicRequestDto> subscriptions = List.of(topicRequest);
      List<ExternalTask> tasks = List.of(externalTask1, externalTask2, externalTask3);

      when(engineClient.fetchAndLock(subscriptions)).thenReturn(tasks);

      // when
      invokeProtectedFetchAndLock(subscriptionManager, subscriptions);

      // then
      Counter topic1Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic1")
          .counter();
      assertEquals(3.0, topic1Counter.count());
    }

    @Test
    @DisplayName("Should handle observation when current observation is null")
    void shouldHandleObservationWhenCurrentObservationIsNull() {
      // given
      var topicRequest = mock(TopicRequestDto.class);
      var externalTask = mock(ExternalTaskImpl.class);
      when(externalTask.getTopicName()).thenReturn("topic1");

      TracingTopicSubscriptionManager managerWithEmptyRegistry = new TracingTopicSubscriptionManager(
          engineClient, typedValues, clientLockDuration, null);

      List<TopicRequestDto> subscriptions = List.of(topicRequest);
      List<ExternalTask> tasks = List.of(externalTask);

      when(engineClient.fetchAndLock(subscriptions)).thenReturn(tasks);

      // when & then - should not throw exception
      assertDoesNotThrow(() -> {
        invokeProtectedFetchAndLock(managerWithEmptyRegistry, subscriptions);
      });
    }
  }

  @Nested
  @DisplayName("Metrics Tests")
  class MetricsTests {

    @Test
    @DisplayName("Should register metrics for multiple topics correctly")
    void shouldRegisterMetricsForMultipleTopicsCorrectly() {
      // given
      var externalTask1 = mock(ExternalTaskImpl.class);
      var externalTask2 = mock(ExternalTaskImpl.class);
      var externalTask3 = mock(ExternalTaskImpl.class);
      when(externalTask1.getTopicName()).thenReturn("topic1");
      when(externalTask2.getTopicName()).thenReturn("topic1");
      when(externalTask3.getTopicName()).thenReturn("topic2");
      List<ExternalTask> tasks = List.of(externalTask1, externalTask2, externalTask3);
      FetchAndLockResponseDto response = new FetchAndLockResponseDto(tasks);

      // when
      invokeRegisterLockedTasksCounter(response);

      // then
      Counter topic1Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic1")
          .counter();
      assertEquals(2.0, topic1Counter.count());

      Counter topic2Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic2")
          .counter();
      assertEquals(1.0, topic2Counter.count());
    }

    @Test
    @DisplayName("Should handle multiple calls with cumulative metrics")
    void shouldHandleMultipleCallsWithCumulativeMetrics() {
      // given
      var externalTask1 = mock(ExternalTaskImpl.class);
      var externalTask2 = mock(ExternalTaskImpl.class);
      var externalTask3 = mock(ExternalTaskImpl.class);
      when(externalTask1.getTopicName()).thenReturn("topic1");
      when(externalTask2.getTopicName()).thenReturn("topic1");
      when(externalTask3.getTopicName()).thenReturn("topic2");
      List<ExternalTask> firstBatch = List.of(externalTask1);
      List<ExternalTask> secondBatch = List.of(externalTask2, externalTask3);

      FetchAndLockResponseDto firstResponse = new FetchAndLockResponseDto(firstBatch);
      FetchAndLockResponseDto secondResponse = new FetchAndLockResponseDto(secondBatch);

      // when
      invokeRegisterLockedTasksCounter(firstResponse);
      invokeRegisterLockedTasksCounter(secondResponse);

      // then
      Counter topic1Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic1")
          .counter();
      assertEquals(2.0, topic1Counter.count()); // 1 from first call + 1 from second call

      Counter topic2Counter = meterRegistry.get("camunda.external.task.worker.fetched.tasks")
          .tag("topic", "topic2")
          .counter();
      assertEquals(1.0, topic2Counter.count()); // 1 from second call
    }
  }

  private void invokeProtectedAcquire(TracingTopicSubscriptionManager manager) {
    try {
      java.lang.reflect.Method method = TracingTopicSubscriptionManager.class
          .getDeclaredMethod("acquire");
      method.setAccessible(true);
      method.invoke(manager);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  private void invokeProtectedFetchAndLock(TracingTopicSubscriptionManager manager,
                                           List<TopicRequestDto> subscriptions) {
    try {
      java.lang.reflect.Method method = TracingTopicSubscriptionManager.class
          .getDeclaredMethod("fetchAndLock", List.class);
      method.setAccessible(true);
      method.invoke(manager, subscriptions);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  private void invokeRegisterLockedTasksCounter(FetchAndLockResponseDto response) {
    try {
      java.lang.reflect.Method method = TracingTopicSubscriptionManager.class
          .getDeclaredMethod("registerLockedTasksCounter", FetchAndLockResponseDto.class);
      method.setAccessible(true);
      method.invoke(subscriptionManager, response);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }
}