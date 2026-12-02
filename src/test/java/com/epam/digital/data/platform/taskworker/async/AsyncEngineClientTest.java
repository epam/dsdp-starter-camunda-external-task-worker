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

import com.epam.digital.data.platform.taskworker.tracing.client.TracingRequestExecutor;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.OrderingConfig;
import org.camunda.bpm.client.task.impl.ExternalTaskImpl;
import org.camunda.bpm.client.topic.impl.dto.FetchAndLockRequestDto;
import org.camunda.bpm.client.topic.impl.dto.TopicRequestDto;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AsyncEngineClient Tests")
class AsyncEngineClientTest {

  @Mock
  private TracingRequestExecutor tracingRequestExecutor;

  @Mock
  private ApplicationEventPublisher applicationEventPublisher;

  private AsyncEngineClient asyncEngineClient;

  private final String workerId = "test-worker-id";
  private final int maxTasks = 10;
  private final Long asyncResponseTimeout = 5000L;
  private final String baseUrl = "http://camunda-engine:8080/engine-rest";

  @BeforeEach
  void setUp() {
    boolean usePriority = true;
    asyncEngineClient = new AsyncEngineClient(
        workerId,
        maxTasks,
        asyncResponseTimeout,
        baseUrl,
        tracingRequestExecutor,
        usePriority,
        mock(OrderingConfig.class)
    );
    asyncEngineClient.setApplicationEventPublisher(applicationEventPublisher);
    asyncEngineClient.setTypedValues(mock(TypedValues.class));
  }

  @Nested
  @DisplayName("Fetch and Lock Tests")
  class FetchAndLockTests {

    @Test
    @DisplayName("Should fetch and lock tasks successfully")
    void shouldFetchAndLockTasksSuccessfully() {
      // given
      var topicRequest1 = mock(TopicRequestDto.class);
      var topicRequest2 = mock(TopicRequestDto.class);
      var externalTask1 = mock(ExternalTaskImpl.class);
      var externalTask2 = mock(ExternalTaskImpl.class);

      List<TopicRequestDto> topics = List.of(topicRequest1, topicRequest2);
      ExternalTaskImpl[] expectedTasks = {externalTask1, externalTask2};

      when(tracingRequestExecutor.postRequest(
          eq(baseUrl + "/external-task/fetchAndLock"),
          any(FetchAndLockRequestDto.class),
          eq(ExternalTaskImpl[].class)
      )).thenReturn(expectedTasks);

      // when
      List<ExternalTask> result = asyncEngineClient.fetchAndLock(topics, 5);

      // then
      assertEquals(2, result.size());
      assertTrue(result.contains(externalTask1));
      assertTrue(result.contains(externalTask2));
    }

    @Test
    @DisplayName("Should limit max tasks to client maximum")
    void shouldLimitMaxTasksToClientMaximum() {
      // given
      var topicRequest = mock(TopicRequestDto.class);
      var externalTask = mock(ExternalTaskImpl.class);

      List<TopicRequestDto> topics = List.of(topicRequest);
      ExternalTaskImpl[] expectedTasks = {externalTask};
      ArgumentCaptor<FetchAndLockRequestDto> requestCaptor = ArgumentCaptor.forClass(FetchAndLockRequestDto.class);

      when(tracingRequestExecutor.postRequest(
          any(String.class),
          requestCaptor.capture(),
          eq(ExternalTaskImpl[].class)
      )).thenReturn(expectedTasks);

      // when - request more than a client maximum
      asyncEngineClient.fetchAndLock(topics, 15);

      // then
      FetchAndLockRequestDto capturedRequest = requestCaptor.getValue();
      assertEquals(maxTasks, capturedRequest.getMaxTasks()); // Should be limited to 10
    }

    @Test
    @DisplayName("Should use provided max tasks when less than client maximum")
    void shouldUseProvidedMaxTasksWhenLessThanClientMaximum() {
      // given
      var topicRequest = mock(TopicRequestDto.class);
      var externalTask = mock(ExternalTaskImpl.class);

      List<TopicRequestDto> topics = List.of(topicRequest);
      ExternalTaskImpl[] expectedTasks = {externalTask};
      ArgumentCaptor<FetchAndLockRequestDto> requestCaptor = ArgumentCaptor.forClass(FetchAndLockRequestDto.class);

      when(tracingRequestExecutor.postRequest(
          any(String.class),
          requestCaptor.capture(),
          eq(ExternalTaskImpl[].class)
      )).thenReturn(expectedTasks);

      // when
      asyncEngineClient.fetchAndLock(topics, 5);

      // then
      FetchAndLockRequestDto capturedRequest = requestCaptor.getValue();
      assertEquals(5, capturedRequest.getMaxTasks());
    }

    @Test
    @DisplayName("Should build correct FetchAndLockRequestDto")
    void shouldBuildCorrectFetchAndLockRequestDto() {
      // given
      var topicRequest1 = mock(TopicRequestDto.class);
      var topicRequest2 = mock(TopicRequestDto.class);
      List<TopicRequestDto> topics = List.of(topicRequest1, topicRequest2);
      ExternalTaskImpl[] expectedTasks = {};
      ArgumentCaptor<FetchAndLockRequestDto> requestCaptor = ArgumentCaptor.forClass(FetchAndLockRequestDto.class);

      when(tracingRequestExecutor.postRequest(
          any(String.class),
          requestCaptor.capture(),
          eq(ExternalTaskImpl[].class)
      )).thenReturn(expectedTasks);

      // when
      asyncEngineClient.fetchAndLock(topics, 8);

      // then
      FetchAndLockRequestDto capturedRequest = requestCaptor.getValue();
      assertEquals(workerId, capturedRequest.getWorkerId());
      assertEquals(8, capturedRequest.getMaxTasks());
      assertEquals(asyncResponseTimeout, capturedRequest.getAsyncResponseTimeout());
      assertEquals(topics, capturedRequest.getTopics());
      assertTrue(capturedRequest.isUsePriority());
    }

    @Test
    @DisplayName("Should construct correct resource URL")
    void shouldConstructCorrectResourceUrl() {
      // given
      var topicRequest = mock(TopicRequestDto.class);
      List<TopicRequestDto> topics = List.of(topicRequest);
      ExternalTaskImpl[] expectedTasks = {};
      ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);

      when(tracingRequestExecutor.postRequest(
          urlCaptor.capture(),
          any(FetchAndLockRequestDto.class),
          eq(ExternalTaskImpl[].class)
      )).thenReturn(expectedTasks);

      // when
      asyncEngineClient.fetchAndLock(topics, 5);

      // then
      String capturedUrl = urlCaptor.getValue();
      assertEquals(baseUrl + "/external-task/fetchAndLock", capturedUrl);
    }
  }

  @Nested
  @DisplayName("Engine Interaction Tests")
  class EngineInteractionTests {

    @Test
    @DisplayName("Should return TracingRequestExecutor instance")
    void shouldReturnTracingRequestExecutorInstance() {
      // when
      TracingRequestExecutor result = asyncEngineClient.engineInteraction();

      // then
      assertSame(tracingRequestExecutor, result);
    }
  }

  @Nested
  @DisplayName("Task Completion Tests")
  class TaskCompletionTests {

    @Test
    @DisplayName("Should complete task and publish event")
    void shouldCompleteTaskAndPublishEvent() {
      // given
      String taskId = "test-task-id";
      Map<String, Object> variables = Map.of("key1", "value1");
      Map<String, Object> localVariables = Map.of("localKey", "localValue");

      // when
      asyncEngineClient.complete(taskId, variables, localVariables);

      // then
      verify(applicationEventPublisher).publishEvent(any(AsyncExternalTaskCompletionEvent.class));
    }
  }
}