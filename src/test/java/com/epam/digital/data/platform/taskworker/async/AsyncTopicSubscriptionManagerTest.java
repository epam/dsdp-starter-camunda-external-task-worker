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

import com.epam.digital.data.platform.taskworker.handler.AbstractExternalTaskHandler;
import io.micrometer.observation.ObservationRegistry;
import org.camunda.bpm.client.impl.EngineClientException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.topic.impl.dto.FetchAndLockResponseDto;
import org.camunda.bpm.client.topic.impl.dto.TopicRequestDto;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AsyncTopicSubscriptionManager Tests")
class AsyncTopicSubscriptionManagerTest {

  @Mock
  private AsyncEngineClient asyncEngineClient;

  @Mock
  private TypedValues typedValues;

  @Mock
  private ObservationRegistry observationRegistry;

  @Mock
  private AbstractAsyncExternalTaskHandler asyncTaskHandler;

  @Mock
  private TopicRequestDto topicRequest;

  @Mock
  private ExternalTask externalTask;

  private AsyncTopicSubscriptionManager subscriptionManager;

  @BeforeEach
  void setUp() throws Exception {
    long clientLockDuration = 10000L;
    subscriptionManager = new AsyncTopicSubscriptionManager(
        asyncEngineClient, typedValues, clientLockDuration, observationRegistry);

    // Setup handler map via reflection
    setupExternalTaskHandlers();
  }

  @Nested
  @DisplayName("Fetch and Lock Tests")
  class FetchAndLockTests {

    @Test
    @DisplayName("Should fetch tasks when capacity is available")
    void shouldFetchTasksWhenCapacityIsAvailable() {
      // given
      List<TopicRequestDto> subscriptions = List.of(topicRequest);
      List<ExternalTask> expectedTasks = List.of(externalTask);

      when(asyncTaskHandler.getQueueRemainingCapacity()).thenReturn(5);
      when(asyncEngineClient.fetchAndLock(subscriptions, 5)).thenReturn(expectedTasks);

      // when
      FetchAndLockResponseDto result = invokeExecuteFetchAndLock(subscriptions);

      // then
      assertEquals(expectedTasks, result.getExternalTasks());
      verify(asyncEngineClient).fetchAndLock(subscriptions, 5);
    }

    @Test
    @DisplayName("Should return empty response when no capacity available")
    void shouldReturnEmptyResponseWhenNoCapacityAvailable() {
      // given
      List<TopicRequestDto> subscriptions = List.of(topicRequest);
      when(asyncTaskHandler.getQueueRemainingCapacity()).thenReturn(0);

      // when
      FetchAndLockResponseDto result = invokeExecuteFetchAndLock(subscriptions);

      // then
      assertTrue(result.getExternalTasks().isEmpty());
      verify(asyncEngineClient, never()).fetchAndLock(any(), anyInt());
    }

    @Test
    @DisplayName("Should handle engine client exception gracefully")
    void shouldHandleEngineClientExceptionGracefully() {
      // given
      List<TopicRequestDto> subscriptions = List.of(topicRequest);

      when(asyncTaskHandler.getQueueRemainingCapacity()).thenReturn(5);
      when(asyncEngineClient.fetchAndLock(subscriptions, 5)).thenThrow(EngineClientException.class);

      // Mock the static LOG.handledEngineClientException method
      try (MockedStatic<org.camunda.bpm.client.impl.ExternalTaskClientLogger> mockLogger =
               mockStatic(org.camunda.bpm.client.impl.ExternalTaskClientLogger.class)) {

        // when
        FetchAndLockResponseDto result = invokeExecuteFetchAndLock(subscriptions);

        // then
        assertNotNull(result);
        assertTrue(result.getExternalTasks().isEmpty());
      }
    }
  }

  @Nested
  @DisplayName("Engine Client Tests")
  class EngineClientTests {

    @Test
    @DisplayName("Should return async engine client")
    void shouldReturnAsyncEngineClient() {
      // when
      AsyncEngineClient result = subscriptionManager.engineClient();

      // then
      assertSame(asyncEngineClient, result);
    }
  }

  @Nested
  @DisplayName("External Task Handler Tests")
  class ExternalTaskHandlerTests {

    @Test
    @DisplayName("Should return first available async task handler")
    void shouldReturnFirstAvailableAsyncTaskHandler() {
      // when
      AbstractAsyncExternalTaskHandler result = subscriptionManager.externalTaskHandler();

      // then
      assertSame(asyncTaskHandler, result);
    }

    @Test
    @DisplayName("Should throw exception when no handlers available")
    void shouldThrowExceptionWhenNoHandlersAvailable() throws Exception {
      // given - clear the handlers map
      Field handlersField = getExternalTaskHandlersField();
      Map<String, AbstractExternalTaskHandler> emptyHandlers = new HashMap<>();
      handlersField.set(subscriptionManager, emptyHandlers);

      // when & then
      assertThrows(NoSuchElementException.class, () -> {
        subscriptionManager.externalTaskHandler();
      });
    }
  }

  @Nested
  @DisplayName("Event Handling Tests")
  class EventHandlingTests {

    @Test
    @DisplayName("Should resume on async completion event")
    void shouldResumeOnAsyncCompletionEvent() {
      // given
      AsyncExternalTaskCompletionEvent event = new AsyncExternalTaskCompletionEvent(asyncEngineClient);

      // when / then
      assertDoesNotThrow(() -> subscriptionManager.handleAsyncEngineCompletion(event));
    }
  }

  // Helper methods
  private void setupExternalTaskHandlers() throws Exception {
    Field handlersField = getExternalTaskHandlersField();
    Map<String, AbstractExternalTaskHandler> handlers = new HashMap<>();
    handlers.put("test-topic", asyncTaskHandler);
    handlersField.set(subscriptionManager, handlers);
  }

  private Field getExternalTaskHandlersField() throws Exception {
    // Access the protected field from parent class
    Field field = subscriptionManager.getClass().getSuperclass().getSuperclass()
        .getDeclaredField("externalTaskHandlers");
    field.setAccessible(true);
    return field;
  }

  private FetchAndLockResponseDto invokeExecuteFetchAndLock(List<TopicRequestDto> subscriptions) {
    try {
      java.lang.reflect.Method method = AsyncTopicSubscriptionManager.class
          .getDeclaredMethod("executeFetchAndLock", List.class);
      method.setAccessible(true);
      return (FetchAndLockResponseDto) method.invoke(subscriptionManager, subscriptions);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }
}