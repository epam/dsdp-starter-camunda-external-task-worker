package com.epam.digital.data.platform.taskworker.handler;

import com.epam.digital.data.platform.starter.audit.model.AuditUserInfo;
import com.epam.digital.data.platform.storage.context.service.ApplicationContextService;
import com.epam.digital.data.platform.taskworker.context.ExternalTaskHolder;
import com.epam.digital.data.platform.taskworker.exception.ExternalTaskException;
import com.epam.digital.data.platform.taskworker.exception.RetryableRuntimeException;
import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.observation.tck.TestObservationRegistryAssert;
import jakarta.validation.constraints.NotNull;
import lombok.Setter;
import org.camunda.bpm.client.exception.ExternalTaskClientException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractExternalTaskHandler Tests")
class AbstractExternalTaskHandlerTest {

  @Mock
  private ApplicationContextService applicationContextService;

  @Mock
  private ApplicationContextService.Service variableService;

  @Mock
  private ExternalTask externalTask;

  @Mock
  private ExternalTaskService externalTaskService;

  private TestObservationRegistry observationRegistry;
  private TestableExternalTaskHandler handler;

  @BeforeEach
  void setUp() {
    observationRegistry = TestObservationRegistry.create();
    handler = new TestableExternalTaskHandler(applicationContextService, observationRegistry);

    // Set up common mock behaviors
    lenient().when(externalTask.getId()).thenReturn("test-task-id");
    lenient().when(externalTask.getProcessInstanceId()).thenReturn("test-process-instance-id");
    lenient().when(externalTask.getProcessDefinitionId()).thenReturn("test-process-definition-id");
    lenient().when(externalTask.getProcessDefinitionKey()).thenReturn("test-process-key");
    lenient().when(externalTask.getWorkerId()).thenReturn("test-worker-id");
    lenient().when(externalTask.getTopicName()).thenReturn("test-topic");

    lenient().when(applicationContextService.vars()).thenReturn(variableService);
  }

  @AfterEach
  void tearDown() {
    // Ensure context is cleaned up after each test
    ExternalTaskHolder.removeExternalTask();
  }

  @Nested
  @DisplayName("Variable Resolution Tests")
  class VariableResolutionTests {

    @Test
    @DisplayName("Should resolve direct variable value")
    void shouldResolveDirectVariableValue() {
      // given
      when(externalTask.getVariable("testVar")).thenReturn("testValue");

      // when
      Optional<String> result = handler.resolveVariable(externalTask, "testVar");

      // then
      assertTrue(result.isPresent());
      assertEquals("testValue", result.get());
    }

    @Test
    @DisplayName("Should return empty when variable not found")
    void shouldReturnEmptyWhenVariableNotFound() {
      // given
      when(externalTask.getVariable("nonExistentVar")).thenReturn(null);

      // when
      Optional<String> result = handler.resolveVariable(externalTask, "nonExistentVar");

      // then
      assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("Should resolve expression variable from external context")
    void shouldResolveExpressionVariableFromExternalContext() {
      // given
      String expressionValue = "{{- userData -}}";
      when(externalTask.getVariable("targetField")).thenReturn(expressionValue);
      when(variableService.get("test-process-instance-id", "userData"))
          .thenReturn(Optional.of("resolved-user-data"));

      // when
      Optional<String> result = handler.resolveVariable(externalTask, "targetField");

      // then
      assertTrue(result.isPresent());
      assertEquals("resolved-user-data", result.get());
    }

    @Test
    @DisplayName("Should handle expression with spaces")
    void shouldHandleExpressionWithSpaces() {
      // given
      String expressionValue = "{{-   userData   -}}";
      when(externalTask.getVariable("targetField")).thenReturn(expressionValue);
      when(variableService.get("test-process-instance-id", "userData"))
          .thenReturn(Optional.of("resolved-data"));

      // when
      Optional<String> result = handler.resolveVariable(externalTask, "targetField");

      // then
      assertTrue(result.isPresent());
      assertEquals("resolved-data", result.get());
    }

    @Test
    @DisplayName("Should return string value when not matching expression pattern")
    void shouldReturnStringValueWhenNotMatchingExpressionPattern() {
      // given
      String nonExpressionValue = "regular-string-value";
      when(externalTask.getVariable("regularVar")).thenReturn(nonExpressionValue);

      // when
      Optional<String> result = handler.resolveVariable(externalTask, "regularVar");

      // then
      assertTrue(result.isPresent());
      assertEquals("regular-string-value", result.get());
    }

    @Test
    @DisplayName("Should handle non-string variables")
    void shouldHandleNonStringVariables() {
      // given
      Integer integerValue = 42;
      when(externalTask.getVariable("intVar")).thenReturn(integerValue);

      // when
      Optional<Integer> result = handler.resolveVariable(externalTask, "intVar");

      // then
      assertTrue(result.isPresent());
      assertEquals(42, result.get());
    }
  }

  @Nested
  @DisplayName("Required Variable Tests")
  class RequiredVariableTests {

    @Test
    @DisplayName("Should resolve required variable successfully")
    void shouldResolveRequiredVariableSuccessfully() {
      // given
      when(externalTask.getVariable("requiredVar")).thenReturn("requiredValue");

      // when
      String result = handler.resolveRequiredVariable(externalTask, "requiredVar");

      // then
      assertEquals("requiredValue", result);
    }

    @Test
    @DisplayName("Should throw exception for missing required variable")
    void shouldThrowExceptionForMissingRequiredVariable() {
      // given
      when(externalTask.getVariable("missingVar")).thenReturn(null);

      // when & then
      IllegalArgumentException exception = assertThrows(
          IllegalArgumentException.class,
          () -> handler.resolveRequiredVariable(externalTask, "missingVar")
      );

      assertTrue(exception.getMessage().contains("Required variable 'missingVar' is missing"));
      assertTrue(exception.getMessage().contains("test-task-id"));
      assertTrue(exception.getMessage().contains("test-process-instance-id"));
    }
  }

  @Nested
  @DisplayName("External Context Variable Tests")
  class ExternalContextVariableTests {

    @Test
    @DisplayName("Should resolve external context variable")
    void shouldResolveExternalContextVariable() {
      // given
      when(variableService.get("test-process-instance-id", "contextVar"))
          .thenReturn(Optional.of("contextValue"));

      // when
      Optional<String> result = handler.resolveExternalContextVariable(externalTask, "contextVar");

      // then
      assertTrue(result.isPresent());
      assertEquals("contextValue", result.get());
    }

    @Test
    @DisplayName("Should return empty for missing external context variable")
    void shouldReturnEmptyForMissingExternalContextVariable() {
      // given
      when(variableService.get("test-process-instance-id", "missingContextVar"))
          .thenReturn(Optional.empty());

      // when
      Optional<String> result = handler.resolveExternalContextVariable(externalTask, "missingContextVar");

      // then
      assertFalse(result.isPresent());
    }
  }

  @Nested
  @DisplayName("Task Execution Tests")
  class TaskExecutionTests {

    @Test
    @DisplayName("Should execute task successfully with variables")
    void shouldExecuteTaskSuccessfullyWithVariables() {
      // given
      Map<String, Object> resultVariables = Map.of("result", "success");
      handler.setExecutionResult(resultVariables);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      verify(externalTaskService).complete(externalTask, resultVariables, Map.of());

      // Verify observation
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.handler.execute")
          .that()
          .hasHighCardinalityKeyValue("external.task.id", "test-task-id")
          .hasHighCardinalityKeyValue("process.instance.id", "test-process-instance-id")
          .hasHighCardinalityKeyValue("process.definition.id", "test-process-definition-id")
          .hasHighCardinalityKeyValue("worker.id", "test-worker-id")
          .hasLowCardinalityKeyValue("topic", "test-topic")
          .hasLowCardinalityKeyValue("process.definition.key", "test-process-key")
          .hasBeenStarted()
          .hasBeenStopped();

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should execute task successfully with null variables")
    void shouldExecuteTaskSuccessfullyWithNullVariables() {
      // given
      handler.setExecutionResult(null);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      verify(externalTaskService).complete(externalTask, Map.of(), Map.of());
      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should handle BPMN error")
    void shouldHandleBpmnError() {
      // given
      ExternalTaskException bpmnException = new ExternalTaskException("BUSINESS_ERROR", "Business validation failed");
      handler.setExecutionException(bpmnException);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      verify(externalTaskService).handleBpmnError(externalTask, "BUSINESS_ERROR", "Business validation failed", Map.of());

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should handle retryable exception")
    void shouldHandleRetryableException() {
      // given
      var retryableRuntimeException = new RetryableRuntimeException(1, 10000L, "Database connection failed");
      handler.setExecutionException(retryableRuntimeException);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      verify(externalTaskService).handleFailure(
          externalTask,
          "Technical error: RetryableRuntimeException",
          "Database connection failed",
          1,
          10000L
      );

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should handle technical failure")
    void shouldHandleTechnicalFailure() {
      // given
      RuntimeException technicalException = new RuntimeException("Database connection failed");
      handler.setExecutionException(technicalException);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      verify(externalTaskService).handleFailure(
          externalTask,
          "Technical error: RuntimeException",
          "Database connection failed",
          0,
          0L
      );

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should include BPM trace correlation when available")
    void shouldIncludeBpmnTraceCorrelationWhenAvailable() {
      // given
      when(externalTask.getVariable("X-TRACING-TRACE-ID")).thenReturn("bpmn-trace-123");
      when(externalTask.getVariable("X-TRACING-SPAN-ID")).thenReturn("bpmn-span-456");
      handler.setExecutionResult(Map.of());

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.handler.execute")
          .that()
          .hasHighCardinalityKeyValue("camunda.bpm.trace-id", "bpmn-trace-123")
          .hasHighCardinalityKeyValue("camunda.bpm.span-id", "bpmn-span-456");

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should not include BPM trace correlation when not available")
    void shouldNotIncludeBpmnTraceCorrelationWhenNotAvailable() {
      // given
      when(externalTask.getVariable("X-TRACING-TRACE-ID")).thenReturn(null);
      when(externalTask.getVariable("X-TRACING-SPAN-ID")).thenReturn(null);
      handler.setExecutionResult(Map.of());

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.handler.execute");

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }

    @Test
    @DisplayName("Should not include BPM trace correlation when only one attribute available")
    void shouldNotIncludeBpmnTraceCorrelationWhenOnlyOneAttributeAvailable() {
      // given
      when(externalTask.getVariable("X-TRACING-TRACE-ID")).thenReturn("bpmn-trace-123");
      when(externalTask.getVariable("X-TRACING-SPAN-ID")).thenReturn(null);
      handler.setExecutionResult(Map.of());

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.external.task.handler.execute");

      assertNull(ExternalTaskHolder.getExternalTask());
      assertNull(ExternalTaskHolder.getExternalTaskService());
    }
  }

  @Nested
  @DisplayName("Protected Method Tests")
  class ProtectedMethodTests {

    @Test
    @DisplayName("Should complete task with provided variables")
    void shouldCompleteTaskWithProvidedVariables() {
      // given
      Map<String, Object> variables = Map.of("key", "value");

      // when
      handler.testCompleteTask(externalTask, externalTaskService, variables);

      // then
      verify(externalTaskService).complete(externalTask, variables, Map.of());
    }

    @Test
    @DisplayName("Should complete task with empty map when variables are null")
    void shouldCompleteTaskWithEmptyMapWhenVariablesAreNull() {
      // when
      handler.testCompleteTask(externalTask, externalTaskService, null);

      // then
      verify(externalTaskService).complete(externalTask, Map.of(), Map.of());
    }

    @Test
    @DisplayName("Should report BPMN error correctly")
    void shouldReportBpmnErrorCorrectly() {
      // given
      ExternalTaskException exception = new ExternalTaskException("ERROR_CODE", "Error message");

      // when
      handler.testReportBpmnError(externalTask, externalTaskService, exception);

      // then
      verify(externalTaskService).handleBpmnError(externalTask, "ERROR_CODE", "Error message", Map.of());
    }

    @Test
    @DisplayName("Should report failure in case if BPMN error propagation failed.")
    void shouldReportFailureInCaseIfBpmnErrorPropagationFailed() {
      // given
      ExternalTaskException exception = new ExternalTaskException("ERROR_CODE", "Error message");
      doThrow(ExternalTaskClientException.class)
          .when(externalTaskService).handleBpmnError(externalTask, "ERROR_CODE", "Error message", Map.of());

      // when
      handler.testReportBpmnError(externalTask, externalTaskService, exception);

      // then
      verify(externalTaskService).handleBpmnError(externalTask, "ERROR_CODE", "Error message", Map.of());
      verify(externalTaskService).handleFailure(externalTask,
          "Technical error: ExternalTaskException",
          "Error message",
          0,
          0L);
    }

    @Test
    @DisplayName("Should report failure correctly")
    void shouldReportFailureCorrectly() {
      // given
      Exception exception = new IllegalStateException("System error");

      // when
      handler.testReportFailure(externalTask, externalTaskService, exception);

      // then
      verify(externalTaskService).handleFailure(
          externalTask,
          "Technical error: IllegalStateException",
          "System error",
          0,
          0L
      );
    }
  }

  @Nested
  @DisplayName("Audit User Info Extraction Tests")
  class AuditUserInfoExtractionTests {

    @Test
    @DisplayName("Should extract keycloakId and userName when x_user_context is present")
    void shouldExtractAllFieldsWhenContextPresent() {
      when(externalTask.getVariable("x_user_context"))
          .thenReturn(Map.of("keycloakId", "user-uuid-123", "userName", "john.doe"));

      AuditUserInfo result = handler.testExtractAuditUserInfo(externalTask);

      assertAll(
          () -> assertNotNull(result),
          () -> assertEquals("user-uuid-123", result.getUserKeycloakId()),
          () -> assertEquals("john.doe", result.getUserName())
      );
    }

    @Test
    @DisplayName("Should return empty AuditUserInfo without NPE when x_user_context is absent")
    void shouldReturnEmptyInfoWhenContextAbsent() {
      when(externalTask.getVariable("x_user_context")).thenReturn(null);

      AuditUserInfo result = handler.testExtractAuditUserInfo(externalTask);

      assertAll(
          () -> assertNotNull(result),
          () -> assertNull(result.getUserKeycloakId()),
          () -> assertNull(result.getUserName())
      );
    }

    @Test
    @DisplayName("Should handle null field values inside x_user_context without NPE")
    void shouldHandleNullFieldsInsideContext() {
      Map<String, Object> ctx = new java.util.HashMap<>();
      ctx.put("keycloakId", null);
      ctx.put("userName", null);
      when(externalTask.getVariable("x_user_context")).thenReturn(ctx);

      AuditUserInfo result = handler.testExtractAuditUserInfo(externalTask);

      assertAll(
          () -> assertNotNull(result),
          () -> assertNull(result.getUserKeycloakId()),
          () -> assertNull(result.getUserName())
      );
    }
  }

  // Testable implementation of AbstractExternalTaskHandler
  @Setter
  private static class TestableExternalTaskHandler extends AbstractExternalTaskHandler {
    // Test control methods
    private Map<String, Object> executionResult = Map.of();
    private Exception executionException;

    public TestableExternalTaskHandler(ApplicationContextService applicationContextService,
                                       TestObservationRegistry observationRegistry) {
      super(applicationContextService, observationRegistry);
    }

    @Override
    protected Map<String, Object> executeExternalTask(@NotNull ExternalTask externalTask,
                                                      @NotNull ExternalTaskService externalTaskService)
        throws ExternalTaskException {
      if (executionException instanceof ExternalTaskException) {
        throw (ExternalTaskException) executionException;
      } else if (executionException instanceof RuntimeException) {
        throw (RuntimeException) executionException;
      } else if (executionException != null) {
        throw new RuntimeException(executionException);
      }
      return executionResult;
    }

    // Expose protected methods for testing
    public void testCompleteTask(ExternalTask externalTask, ExternalTaskService externalTaskService,
                                 Map<String, Object> variables) {
      completeTask(externalTask, externalTaskService, variables);
    }

    public void testReportBpmnError(ExternalTask externalTask, ExternalTaskService externalTaskService,
                                    ExternalTaskException exception) {
      reportBpmnError(externalTask, externalTaskService, exception);
    }

    public void testReportFailure(ExternalTask externalTask, ExternalTaskService externalTaskService,
                                  Exception exception) {
      reportFailure(externalTask, externalTaskService, exception);
    }

    public AuditUserInfo testExtractAuditUserInfo(ExternalTask externalTask) {
      return extractAuditUserInfo(externalTask);
    }
  }
}
