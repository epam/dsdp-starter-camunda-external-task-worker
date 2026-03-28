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

package com.epam.digital.data.platform.taskworker.handler;

import com.epam.digital.data.platform.taskworker.BaseIT;
import com.epam.digital.data.platform.taskworker.ExternalTaskHandlerAutoConfiguration;
import com.epam.digital.data.platform.taskworker.config.EmbeddedRedisConfig;
import com.epam.digital.data.platform.taskworker.config.TestConfig;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.awaitility.Awaitility;
import org.camunda.bpm.client.task.impl.dto.BpmnErrorRequestDto;
import org.camunda.bpm.client.task.impl.dto.CompleteRequestDto;
import org.camunda.bpm.client.task.impl.dto.FailureRequestDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.boot.autoconfigure.cache.CacheAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Integration test for AbstractExternalTaskHandler focusing on real interactions with
 * ApplicationContextService and Redis.
 */
@SpringBootTest(classes = {
    ExternalTaskHandlerAutoConfiguration.class,
    EmbeddedRedisConfig.class,
    TestConfig.class,
    BaseIT.TestTaskHandler.class,
    CacheAutoConfiguration.class
})
@ActiveProfiles({"test", "redis"})
class AbstractExternalTaskHandlerRedisIT extends BaseIT {

  @Test
  @DisplayName("Should execute task and set external context variables")
  void shouldExecuteTaskAndSetExternalContextVariables() throws JsonProcessingException {
    // Arrange
    externalTask.setVariables(Map.of(
        "inputVar", toTypedValue("test-input"),
        "requiredVar", toTypedValue("test-input")
    ));

    mockFetchAndLock();
    mockComplete();

    // Act
    client.start();

    // Assert
    var completeRequestDto = new CompleteRequestDto("test-worker-unique-identifier", Map.of("requiredVarProcessed", toTypedValue("test-input-processed")), Map.of());
    Awaitility.await().atMost(2, TimeUnit.SECONDS)
        .until(() -> verifyComplete(completeRequestDto));

    // Verify that the variable was saved in external context
    Optional<String> savedVar = applicationContextService.vars().get(PROCESS_INSTANCE_ID, "contextVar");
    assertThat(savedVar).isPresent()
        .contains("test-input");
  }

  @Test
  @DisplayName("Should resolve complex objects from external context")
  void shouldResolveComplexObjectsFromExternalContext() throws JsonProcessingException {
    // Arrange
    var payload = Map.of("name", "john", "age", 30);
    applicationContextService.vars().put(PROCESS_INSTANCE_ID, "complexVar", payload);
    externalTask.setVariables(Map.of("payloadRef", toTypedValue("{{- complexVar -}}")));

    mockFetchAndLock();
    mockComplete();

    // Act
    client.start();

    var completeRequestDto = new CompleteRequestDto("test-worker-unique-identifier", Map.of("processedName", toTypedValue("JOHN"), "ageNextYear", toTypedValue(31)), Map.of());
    Awaitility.await().atMost(2, TimeUnit.SECONDS)
        .until(() -> verifyComplete(completeRequestDto));
  }

  @Test
  @DisplayName("Should handle expression resolution failure gracefully")
  void shouldHandleExpressionResolutionFailureGracefully() throws JsonProcessingException {
    // Arrange
    externalTask.setVariables(Map.of("payloadRef", toTypedValue("{{- nonExistentVar -}}")));

    mockFetchAndLock();
    mockBpmnError();

    // Act
    client.start();

    // Assert - Should report error through handleBpmnError
    var bpmnErrorRequestDto = new BpmnErrorRequestDto("test-worker-unique-identifier", "VARIABLE_NOT_FOUND", "Referenced variable not found in context", Map.of());
    Awaitility.await().atMost(2, TimeUnit.SECONDS)
        .until(() -> verifyBpmnError(bpmnErrorRequestDto));

    verifyCompleteNeverCalled();
  }

  @Test
  @DisplayName("Should handle unexpected exceptions properly")
  void shouldHandleUnexpectedExceptionsProperly() throws JsonProcessingException {
    // Arrange
    externalTask.setVariables(Map.of("inputVar", toTypedValue("crash")));

    mockFetchAndLock();
    mockFailure();

    // Act
    client.start();

    // Assert
    var failureRequestDto = new FailureRequestDto("test-worker-unique-identifier", "Technical error: RuntimeException", "Simulated crash", 0, 0L, Map.of(), Map.of());
    Awaitility.await().atMost(2, TimeUnit.SECONDS)
        .until(() -> verifyFailure(failureRequestDto));

    verifyCompleteNeverCalled();
    verifyBpmnErrorNeverCalled();
  }

  @Test
  @DisplayName("Should handle retryable exceptions properly")
  void shouldHandleRetryableExceptionsProperly() throws JsonProcessingException {
    // Arrange
    externalTask.setVariables(Map.of("inputVar", toTypedValue("retryableCrash")));

    mockFetchAndLock();
    mockFailure();

    // Act
    client.start();

    // Assert
    var failureRequestDto = new FailureRequestDto("test-worker-unique-identifier", "Technical error: RetryableRuntimeException", "Simulated crash", 1, 20000L, Map.of(), Map.of());
    Awaitility.await().atMost(2, TimeUnit.SECONDS)
        .until(() -> verifyFailure(failureRequestDto));

    verifyCompleteNeverCalled();
    verifyBpmnErrorNeverCalled();
  }

  @Test
  @DisplayName("Should report failure when required variable is missing")
  void shouldReportFailureWhenRequiredVariableIsMissing() throws JsonProcessingException {
    // Arrange
    externalTask.setVariables(Map.of());

    mockFetchAndLock();
    mockFailure();
    // Act
    client.start();

    // Assert
    var failureRequestDto = new FailureRequestDto("test-worker-unique-identifier", "Technical error: IllegalArgumentException", "Required variable 'requiredVar' is missing in task test-task-id (process instance: test-process-instance)", 0, 0L, Map.of(), Map.of());
    Awaitility.await().atMost(2, TimeUnit.SECONDS)
        .until(() -> verifyFailure(failureRequestDto));

    verifyCompleteNeverCalled();
    verifyBpmnErrorNeverCalled();
  }
}
