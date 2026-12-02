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

import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.observation.tck.TestObservationRegistryAssert;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.task.ExternalTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TracingExternalTaskService Tests")
class TracingExternalTaskServiceTest {

  @Mock
  private EngineClient engineClient;

  @Mock
  private ExternalTask externalTask;

  private TestObservationRegistry observationRegistry;
  private TracingExternalTaskService tracingService;

  @BeforeEach
  void setUp() {
    observationRegistry = TestObservationRegistry.create();
    tracingService = new TracingExternalTaskService(engineClient, observationRegistry);

    // Set up common mock behaviors
    lenient().when(externalTask.getId()).thenReturn("test-task-id");
    lenient().when(externalTask.getTopicName()).thenReturn("test-topic");
    when(engineClient.getWorkerId()).thenReturn("test-worker-id");
  }

  @Nested
  @DisplayName("Complete Task Tests")
  class CompleteTaskTests {

    @Test
    @DisplayName("Should complete task with observation and correct tags")
    void shouldCompleteTaskWithObservationAndCorrectTags() {
      // given
      Map<String, Object> variables = Map.of("result", "success");
      Map<String, Object> localVariables = Map.of("local", "value");

      // Create a spy to verify a super method call
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).complete(anyString(), any(), any());

      // when
      spyService.complete(externalTask, variables, localVariables);

      // then
      verify(spyService).complete("test-task-id", variables, localVariables);

      // Verify observation was created with the correct name and tags
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.complete.task")
          .that()
          .hasHighCardinalityKeyValue("external.task.id", "test-task-id")
          .hasHighCardinalityKeyValue("worker.id", "test-worker-id")
          .hasLowCardinalityKeyValue("topic", "test-topic")
          .hasBeenStarted()
          .hasBeenStopped();
    }

    @Test
    @DisplayName("Should complete task with null variables")
    void shouldCompleteTaskWithNullVariables() {
      // given
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).complete(anyString(), isNull(), isNull());

      // when
      spyService.complete(externalTask, null, null);

      // then
      verify(spyService).complete("test-task-id", null, null);

      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.complete.task");
    }

    @Test
    @DisplayName("Should complete task with empty variables")
    void shouldCompleteTaskWithEmptyVariables() {
      // given
      Map<String, Object> emptyMap = Map.of();
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).complete(anyString(), any(), any());

      // when
      spyService.complete(externalTask, emptyMap, emptyMap);

      // then
      verify(spyService).complete("test-task-id", emptyMap, emptyMap);

      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.complete.task");
    }
  }

  @Nested
  @DisplayName("Handle Failure Tests")
  class HandleFailureTests {

    @Test
    @DisplayName("Should handle failure with observation and correct tags")
    void shouldHandleFailureWithObservationAndCorrectTags() {
      // given
      String errorMessage = "Connection timeout";
      String errorDetails = "Database connection timed out after 30 seconds";
      int retries = 3;
      long retryTimeout = 60000L;

      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).handleFailure(anyString(), anyString(), anyString(), anyInt(), anyLong());

      // when
      spyService.handleFailure(externalTask, errorMessage, errorDetails, retries, retryTimeout);

      // then
      verify(spyService).handleFailure("test-task-id", errorMessage, errorDetails, retries, retryTimeout);

      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.handle.failure")
          .that()
          .hasHighCardinalityKeyValue("external.task.id", "test-task-id")
          .hasHighCardinalityKeyValue("worker.id", "test-worker-id")
          .hasHighCardinalityKeyValue("error-message", errorMessage)
          .hasHighCardinalityKeyValue("retries", "3")
          .hasLowCardinalityKeyValue("topic", "test-topic")
          .hasBeenStarted()
          .hasBeenStopped();
    }

    @Test
    @DisplayName("Should handle failure with zero retries")
    void shouldHandleFailureWithZeroRetries() {
      // given
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).handleFailure(anyString(), anyString(), anyString(), anyInt(), anyLong());

      // when
      spyService.handleFailure(externalTask, "error", "details", 0, 0L);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.handle.failure")
          .that()
          .hasHighCardinalityKeyValue("retries", "0");
    }
  }

  @Nested
  @DisplayName("Handle BPMN Error Tests")
  class HandleBpmnErrorTests {

    @Test
    @DisplayName("Should handle BPMN error with observation and correct tags")
    void shouldHandleBpmnErrorWithObservationAndCorrectTags() {
      // given
      String errorCode = "VALIDATION_ERROR";
      String errorMessage = "Invalid input data";
      Map<String, Object> variables = Map.of("errorDetails", "Field X is required");

      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).handleBpmnError(anyString(), anyString(), anyString(), any());

      // when
      spyService.handleBpmnError(externalTask, errorCode, errorMessage, variables);

      // then
      verify(spyService).handleBpmnError("test-task-id", errorCode, errorMessage, variables);

      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.handle.bpmn.error")
          .that()
          .hasHighCardinalityKeyValue("external-task.id", "test-task-id")
          .hasHighCardinalityKeyValue("worker.id", "test-worker-id")
          .hasHighCardinalityKeyValue("error-message", errorMessage)
          .hasLowCardinalityKeyValue("topic", "test-topic")
          .hasBeenStarted()
          .hasBeenStopped();
    }

    @Test
    @DisplayName("Should handle BPMN error with null variables")
    void shouldHandleBpmnErrorWithNullVariables() {
      // given
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).handleBpmnError(anyString(), anyString(), anyString(), isNull());

      // when
      spyService.handleBpmnError(externalTask, "ERROR_CODE", "message", null);

      // then
      verify(spyService).handleBpmnError("test-task-id", "ERROR_CODE", "message", null);

      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.handle.bpmn.error");
    }
  }

  @Nested
  @DisplayName("Multiple Operations Tests")
  class MultipleOperationsTests {

    @Test
    @DisplayName("Should create separate observations for multiple operations")
    void shouldCreateSeparateObservationsForMultipleOperations() {
      // given
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).complete(anyString(), any(), any());
      doNothing().when(spyService).handleFailure(anyString(), anyString(), anyString(), anyInt(), anyLong());
      doNothing().when(spyService).handleBpmnError(anyString(), anyString(), anyString(), any());

      // when
      spyService.complete(externalTask, Map.of(), Map.of());
      spyService.handleFailure(externalTask, "error", "details", 1, 1000L);
      spyService.handleBpmnError(externalTask, "CODE", "message", Map.of());

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasNumberOfObservationsEqualTo(3)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.complete.task")
          .that().backToTestObservationRegistry()
          .hasObservationWithNameEqualTo("camunda.external.task.worker.handle.failure")
          .that().backToTestObservationRegistry()
          .hasObservationWithNameEqualTo("camunda.external.task.worker.handle.bpmn.error");
    }
  }

  @Nested
  @DisplayName("Edge Cases Tests")
  class EdgeCasesTests {

    @Test
    @DisplayName("Should handle different task IDs and topics correctly")
    void shouldHandleDifferentTaskIdsAndTopicsCorrectly() {
      // given
      ExternalTask anotherTask = mock(ExternalTask.class);
      when(anotherTask.getId()).thenReturn("another-task-id");
      when(anotherTask.getTopicName()).thenReturn("another-topic");

      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).complete(anyString(), any(), any());

      // when
      spyService.complete(anotherTask, Map.of(), Map.of());

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.complete.task")
          .that()
          .hasHighCardinalityKeyValue("external.task.id", "another-task-id")
          .hasLowCardinalityKeyValue("topic", "another-topic");
    }

    @Test
    @DisplayName("Should handle different worker IDs correctly")
    void shouldHandleDifferentWorkerIdsCorrectly() {
      // given
      when(engineClient.getWorkerId()).thenReturn("different-worker");
      TracingExternalTaskService spyService = spy(tracingService);
      doNothing().when(spyService).complete(anyString(), any(), any());

      // when
      spyService.complete(externalTask, Map.of(), Map.of());

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.worker.complete.task")
          .that()
          .hasHighCardinalityKeyValue("worker.id", "different-worker");
    }
  }
}