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

import com.epam.digital.data.platform.storage.context.service.ApplicationContextService;
import com.epam.digital.data.platform.taskworker.context.ExternalTaskHolder;
import com.epam.digital.data.platform.taskworker.exception.ExternalTaskException;
import com.epam.digital.data.platform.taskworker.exception.RetryableRuntimeException;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.camunda.bpm.client.exception.ExternalTaskClientException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.epam.digital.data.platform.starter.audit.model.AuditUserInfo;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Abstract base class for external task handlers that provides comprehensive infrastructure
 * for Camunda external task processing with distributed tracing, variable resolution,
 * and standardized error handling.
 *
 * <p>This class serves as the foundation for all external task handlers in the platform,
 * offering common functionality that eliminates boilerplate code and ensures consistent
 * behavior across different task implementations.
 *
 * <p><strong>Core Features:</strong>
 * <ul>
 *   <li><strong>Variable Resolution:</strong> Advanced variable lookup with expression evaluation
 *       and type conversion, supporting both direct variables and variable references</li>
 *   <li><strong>Distributed Tracing:</strong> Automatic instrumentation with Micrometer observations
 *       and Camunda BPM trace correlation for end-to-end observability</li>
 *   <li><strong>Thread-Local Context:</strong> Automatic management of task context using
 *       {@link ExternalTaskHolder} for cross-cutting concerns</li>
 *   <li><strong>Error Handling:</strong> Standardized handling of both business errors
 *       (BPMN errors) and technical failures with appropriate retry strategies</li>
 *   <li><strong>External Context Integration:</strong> Seamless integration with application
 *       context services for accessing process-scoped variables</li>
 * </ul>
 *
 * <p><strong>Variable Expression Support:</strong>
 * <p>The handler supports expression evaluation for variable indirection using the pattern
 * {@code {{- variableName -}}}. When a string variable matches this pattern, it will be
 * resolved to the referenced variable's value, enabling dynamic variable references in
 * process definitions.
 *
 * <p><strong>Observability:</strong>
 * <p>All task executions are automatically instrumented with distributed tracing observations
 * that include:
 * <ul>
 *   <li>Task identification (ID, topic, worker)</li>
 *   <li>Process context (instance ID, definition ID/key)</li>
 *   <li>Camunda BPM trace correlation when available</li>
 *   <li>High and low cardinality tags for efficient querying and detailed analysis</li>
 * </ul>
 *
 * <p><strong>Usage Example:</strong>
 * <pre>{@code
 * @Component
 * public class MyTaskHandler extends AbstractExternalTaskHandler {
 *
 *     @Override
 *     protected Map<String, Object> executeExternalTask(
 *             ExternalTask externalTask,
 *             ExternalTaskService externalTaskService) throws ExternalTaskException {
 *
 *         // Resolve required variables with automatic type conversion
 *         String documentId = resolveRequiredVariable(externalTask, "documentId");
 *         Optional<String> comment = resolveVariable(externalTask, "comment");
 *
 *         // Perform business logic
 *         processDocument(documentId, comment.orElse(""));
 *
 *         // Return variables to set in process instance
 *         return Map.of("processed", true, "timestamp", Instant.now());
 *     }
 * }
 * }</pre>
 *
 * @see ExternalTaskHandler
 * @see ExternalTaskHolder
 * @see ApplicationContextService
 */
@Slf4j
@RequiredArgsConstructor
public abstract class AbstractExternalTaskHandler implements ExternalTaskHandler {

  /**
   * Regular expression pattern for matching variable reference expressions.
   * Matches patterns like {@code {{- variableName -}}} for variable indirection.
   */
  private static final Pattern EXPRESSION_PATTERN = Pattern.compile("^\\{\\{- *(\\w+) *-}}$");

  /**
   * Error message template for missing required variables.
   */
  private static final String MISSING_REQUIRED_VARIABLE =
      "Required variable '%s' is missing in task %s (process instance: %s)";

  /**
   * Service for accessing application context and process-scoped variables.
   */
  protected final ApplicationContextService applicationContextService;

  /**
   * Registry for creating and managing distributed tracing observations.
   */
  protected final ObservationRegistry observationRegistry;

  /**
   * Abstract method that concrete task handlers must implement to provide specific task execution logic.
   *
   * <p>This method is called by the framework after setting up the execution context and should
   * contain the core business logic for processing the external task. The method can access
   * task variables using the provided resolution methods and should return any variables
   * that need to be set in the process instance upon task completion.
   *
   * <p>If the implementation encounters a business error that should be handled by the BPMN
   * process definition (e.g., validation failures, business rule violations), it should
   * throw an {@link ExternalTaskException} with an appropriate error code that corresponds
   * to a BPMN error event in the process.
   *
   * <p>For retryable technical exceptions (e.g., network timeouts, temporary service unavailability),
   * throw a {@link RetryableRuntimeException} with appropriate retry count and delay parameters.
   * This will trigger the retry mechanism with the specified configuration.
   *
   * <p>For non-retryable technical exceptions (e.g., permanent configuration errors,
   * unrecoverable system failures), throw regular runtime exceptions which will be handled
   * as technical failures without retry attempts.
   *
   * @param externalTask        the external task to execute, containing task metadata and variables
   * @param externalTaskService the service for interacting with the Camunda engine
   * @return a map of variables to add to the process instance upon task completion,
   * or {@code null} if no variables should be added
   * @throws ExternalTaskException     if a business error occurs, that should be reported as a BPMN error
   * @throws RetryableRuntimeException if a retryable technical error occurs, that should trigger retry logic
   * @throws RuntimeException          if a non-retryable technical error occurs, that should not be retried
   */
  @Nullable
  protected abstract Map<String, Object> executeExternalTask(
      @NonNull ExternalTask externalTask,
      @NonNull ExternalTaskService externalTaskService) throws ExternalTaskException, RetryableRuntimeException;

  /**
   * Resolves a variable from the external task with support for expression evaluation and type conversion.
   *
   * <p>This method provides advanced variable resolution capabilities:
   * <ul>
   *   <li><strong>Direct Resolution:</strong> Returns the variable value if found directly on the task</li>
   *   <li><strong>Expression Evaluation:</strong> If the variable value is a string matching the pattern
   *       {@code {{- variableName -}}}, resolves the referenced variable from the external context</li>
   *   <li><strong>Type Safety:</strong> Attempts to cast the resolved value to the expected type</li>
   * </ul>
   *
   * <p>Expression evaluation enables variable indirection, allowing process definitions to reference
   * variables dynamically. For example, if a task variable {@code targetField} contains the value
   * {@code {{- userData -}}}, this method will resolve it to the value of the {@code userData}
   * variable from the external context.
   *
   * @param <T>          the expected type of the variable value
   * @param externalTask the external task containing the variables
   * @param variableName the name of the variable to resolve
   * @return an {@link Optional} containing the resolved variable value if found and convertible,
   * or {@link Optional#empty()} if not found
   * @throws ClassCastException if the variable exists but cannot be cast to the expected type
   * @see #resolveExternalContextVariable(ExternalTask, String)
   */
  @NonNull
  protected <T> Optional<T> resolveVariable(
      @NonNull ExternalTask externalTask,
      @NonNull String variableName) {

    log.debug("Resolving variable '{}' from task {} (process instance: {})",
        variableName, externalTask.getId(), externalTask.getProcessInstanceId());

    // Get the variable value
    var variable = externalTask.getVariable(variableName);
    if (variable == null) {
      log.debug("Variable '{}' not found in task {}", variableName, externalTask.getId());
      return Optional.empty();
    }

    // Handle expressions in string variables
    if (variable instanceof String stringVariable) {
      var matcher = EXPRESSION_PATTERN.matcher(stringVariable);
      if (matcher.matches()) {
        String referencedVariableName = matcher.group(1);
        log.debug("Variable '{}' contains reference to '{}', resolving referenced variable",
            variableName, referencedVariableName);
        return resolveExternalContextVariable(externalTask, referencedVariableName);
      }
    }

    return Optional.of((T) variable);
  }

  /**
   * Resolves a required variable from the external task, throwing an exception if not found.
   *
   * <p>This method is a convenience wrapper around {@link #resolveVariable(ExternalTask, String)}
   * that ensures the variable exists and is accessible. It's particularly useful for mandatory
   * task parameters that must be present for successful task execution.
   *
   * <p>The method provides detailed error information when a required variable is missing,
   * including the task ID and process instance ID for debugging purposes.
   *
   * @param <T>          the expected type of the variable value
   * @param externalTask the external task containing the variables
   * @param variableName the name of the required variable to resolve
   * @return the resolved variable value, never {@code null}
   * @throws IllegalArgumentException if the variable doesn't exist or cannot be resolved
   * @throws ClassCastException       if the variable exists but cannot be cast to the expected type
   * @see #resolveVariable(ExternalTask, String)
   */
  @NonNull
  protected <T> T resolveRequiredVariable(
      @NonNull ExternalTask externalTask,
      @NonNull String variableName) {

    return this.<T>resolveVariable(externalTask, variableName)
        .orElseThrow(() -> {
          String errorMsg = String.format(MISSING_REQUIRED_VARIABLE,
              variableName, externalTask.getId(), externalTask.getProcessInstanceId());
          log.warn(errorMsg);
          return new IllegalArgumentException(errorMsg);
        });
  }

  /**
   * Resolves a variable from the external application context service.
   *
   * <p>This method accesses process-scoped variables that are stored in the external context
   * rather than directly on the task. This is useful for variables that are shared across
   * multiple tasks in the same process instance or for accessing computed values that are
   * maintained outside the process engine.
   *
   * <p>The resolution uses the process instance ID from the external task to access the
   * appropriate context scope in the application context service.
   *
   * @param <T>          the expected type of the variable value
   * @param externalTask the external task providing the process instance context
   * @param variableName the name of the variable to resolve from the external context
   * @return an {@link Optional} containing the resolved variable value if found,
   * or {@link Optional#empty()} if not found in the external context
   * @see ApplicationContextService
   */
  @NonNull
  protected <T> Optional<T> resolveExternalContextVariable(
      @NonNull ExternalTask externalTask,
      @NonNull String variableName) {

    String processInstanceId = externalTask.getProcessInstanceId();
    log.debug("Resolving external context variable '{}' for process instance '{}'",
        variableName, processInstanceId);

    return applicationContextService.vars().get(processInstanceId, variableName);
  }

  /**
   * Extracts audit user information from the {@code x_user_context} process variable.
   *
   * <p>Reads {@code keycloakId} and {@code userName} from the context map. When the variable
   * is absent, returns an empty {@link AuditUserInfo} — no {@code NullPointerException} is thrown.
   *
   * @param externalTask the current external task
   * @return audit user info populated from the context variable, or an empty instance if absent;
   *     never {@code null}
   */
  @NonNull
  @SuppressWarnings("unchecked")
  protected AuditUserInfo extractAuditUserInfo(@NonNull ExternalTask externalTask) {
    var ctx = this.<Map<String, Object>>resolveVariable(externalTask, "x_user_context").orElse(null);
    var info = new AuditUserInfo();
    if (ctx != null) {
      info.setUserKeycloakId((String) ctx.get("keycloakId"));
      info.setUserName((String) ctx.get("userName"));
    }
    return info;
  }

  /**
   * Completes the external task successfully with the provided process variables.
   *
   * <p>This method handles the successful completion of an external task by:
   * <ul>
   *   <li>Setting the provided variables in the process instance</li>
   *   <li>Ensuring empty collections are handled properly</li>
   *   <li>Providing appropriate logging for debugging and monitoring</li>
   * </ul>
   *
   * <p>The method automatically handles {@code null} variable maps by substituting an empty map,
   * ensuring consistent behavior regardless of the implementation's return value.
   *
   * @param externalTask        the external task to complete
   * @param externalTaskService the service for interacting with the Camunda engine
   * @param variables           the variables to add to the process instance, may be {@code null}
   */
  protected void completeTask(
      @NonNull ExternalTask externalTask,
      @NonNull ExternalTaskService externalTaskService,
      @Nullable Map<String, Object> variables) {

    log.debug("Completing task {} with {} variables",
        externalTask.getId(), variables != null ? variables.size() : 0);

    externalTaskService.complete(externalTask, variables != null ? variables : new HashMap<>(), Map.of());
  }

  /**
   * Reports a BPMN error for the external task to be handled by the process definition.
   *
   * <p>BPMN errors represent expected business exceptions that can be caught and handled
   * by error boundary events in the process definition. This method converts
   * {@link ExternalTaskException} instances into BPMN errors that the process engine
   * can route to appropriate error handling flows.
   *
   * <p>Common use cases for BPMN errors include:
   * <ul>
   *   <li>Validation failures that should trigger alternative process paths</li>
   *   <li>Business rule violations that require manual intervention</li>
   *   <li>Resource unavailability that should be handled gracefully</li>
   * </ul>
   *
   * @param externalTask        the external task that encountered the business error
   * @param externalTaskService the service for interacting with the Camunda engine
   * @param exception           the exception containing the BPMN error code and message
   * @see ExternalTaskException
   */
  protected void reportBpmnError(
      @NonNull ExternalTask externalTask,
      @NonNull ExternalTaskService externalTaskService,
      @NonNull ExternalTaskException exception) {

    String errorCode = exception.getCode();
    String errorMessage = exception.getMessage();

    log.info("Reporting BPMN error for task {} (process instance: {}): code={}, message={}",
        externalTask.getId(), externalTask.getProcessInstanceId(), errorCode, errorMessage);

    try {
      externalTaskService.handleBpmnError(externalTask, errorCode, errorMessage, exception.getVariables());
    } catch (ExternalTaskClientException e) {
      log.debug("Failed to report BPMN error for task {}: {}", externalTask.getId(), e.getMessage());
      reportFailure(externalTask, externalTaskService, exception);
    }
  }

  /**
   * Reports a technical failure for the external task with configurable retry behavior.
   *
   * <p>Technical failures represent system errors that may or may not be recoverable
   * through retry attempts. This method intelligently handles both retryable and
   * non-retryable technical failures by examining the exception type and configuring
   * the appropriate retry strategy.
   *
   * <p>For {@link RetryableRuntimeException} instances, the method uses the retry
   * configuration specified in the exception (retry count and delay). For all other
   * exceptions, it reports the failure with no retry attempts and a short lock timeout.
   *
   * <p>Examples of retryable technical failures include:
   * <ul>
   *   <li>Network timeouts</li>
   *   <li>Temporary service unavailability</li>
   *   <li>Rate limiting errors</li>
   *   <li>Temporary database connection issues</li>
   * </ul>
   *
   * <p>Examples of non-retryable technical failures include:
   * <ul>
   *   <li>Configuration errors</li>
   *   <li>Authentication failures</li>
   *   <li>Permanent system errors</li>
   *   <li>Unexpected runtime exceptions</li>
   * </ul>
   *
   * @param externalTask        the external task that encountered the technical error
   * @param externalTaskService the service for interacting with the Camunda engine
   * @param exception           the exception that caused the technical failure; if this is a
   *                           {@link RetryableRuntimeException}, its retry configuration will be used
   */
  protected void reportFailure(
      @NonNull ExternalTask externalTask,
      @NonNull ExternalTaskService externalTaskService,
      @NonNull Exception exception) {
    int retries = 0;
    long retryTimeout = 0;

    if (exception instanceof RetryableRuntimeException retryableException) {
      retries = retryableException.getRetryCount();
      retryTimeout = retryableException.getRetryDelayInMillis();
    }

    log.error("Task {} (process instance: {}) failed with error: {}",
        externalTask.getId(), externalTask.getProcessInstanceId(), exception.getMessage(), exception);

    externalTaskService.handleFailure(
        externalTask,
        "Technical error: " + exception.getClass().getSimpleName(),
        exception.getMessage(),
        retries,
        retryTimeout);
  }

  /**
   * Executes the external task with comprehensive distributed tracing and context management.
   *
   * <p>This method serves as the main entry point for external task execution and provides
   * the complete execution lifecycle management:
   * <ol>
   *   <li><strong>Observation Creation:</strong> Creates a distributed tracing observation
   *       with comprehensive metadata including task, process, and worker information</li>
   *   <li><strong>Context Setup:</strong> Establishes thread-local context using {@link ExternalTaskHolder}</li>
   *   <li><strong>Task Execution:</strong> Delegates to the abstract {@link #executeExternalTask} method</li>
   *   <li><strong>Result Handling:</strong> Completes or reports errors based on an execution outcome</li>
   *   <li><strong>Context Cleanup:</strong> Ensures thread-local resources are properly cleaned up</li>
   * </ol>
   *
   * <p>The method handles four types of execution outcomes:
   * <ul>
   *   <li><strong>Success:</strong> Task completes normally and variables are set in the process</li>
   *   <li><strong>BPMN Error:</strong> {@link ExternalTaskException} is caught and reported as a BPMN error</li>
   *   <li><strong>Retryable Technical Failure:</strong> {@link RetryableRuntimeException} is caught and
   *       reported as a technical failure with retry configuration (retry count and delay)</li>
   *   <li><strong>Non-retryable Technical Failure:</strong> Any other runtime exception is reported
   *       as a technical failure without retry attempts</li>
   * </ul>
   *
   * <p>All executions are automatically instrumented with distributed tracing observations
   * that include both standard OpenTelemetry attributes and Camunda-specific correlation
   * information when available. Exception handling ensures that all failures are properly
   * traced and reported to the Camunda engine with appropriate failure modes.
   *
   * @param externalTask        the external task to be executed
   * @param externalTaskService the external task service for interacting with the Camunda engine
   * @see #executeExternalTask(ExternalTask, ExternalTaskService)
   * @see #createObservation(ExternalTask)
   */
  @Override
  public void execute(ExternalTask externalTask, ExternalTaskService externalTaskService) {
    var observation = createObservation(externalTask);
    observation.observe(() -> executeCore(externalTask, externalTaskService));
  }

  /**
   * Core execution logic with context management and error handling.
   *
   * <p>This method implements the actual task execution flow with proper exception handling
   * and thread-local context management. It ensures that the task context is available
   * throughout the execution and is properly cleaned up regardless of the outcome.
   *
   * @param externalTask        the external task to execute
   * @param externalTaskService the service for task interaction
   */
  private void executeCore(ExternalTask externalTask, ExternalTaskService externalTaskService) {
    try {
      log.debug("Starting execution of external task {} (process instance: {})",
          externalTask.getId(), externalTask.getProcessInstanceId());

      ExternalTaskHolder.setExternalTask(externalTask, externalTaskService);
      var variables = executeExternalTask(externalTask, externalTaskService);
      completeTask(externalTask, externalTaskService, variables);

      log.debug("Completed execution of external task {} (process instance: {})",
          externalTask.getId(), externalTask.getProcessInstanceId());
    } catch (ExternalTaskException e) {
      reportBpmnError(externalTask, externalTaskService, e);
    } catch (Exception e) {
      reportFailure(externalTask, externalTaskService, e);
    } finally {
      log.trace("Cleaning up thread-local context for task {}", externalTask.getId());
      ExternalTaskHolder.removeExternalTask();
    }
  }

  /**
   * Creates a comprehensive distributed tracing observation for the external task execution.
   *
   * <p>This method builds an observation with both high and low cardinality tags to provide
   * detailed tracing information while maintaining query performance:
   *
   * <ul>
   *   <li><strong>High Cardinality Tags:</strong> Unique identifiers like task ID, process instance ID,
   *       and worker ID that provide detailed tracing but are not suitable for aggregation</li>
   *   <li><strong>Low Cardinality Tags:</strong> Categorical values like topic name and process definition
   *       key that enable efficient querying and aggregation across multiple executions</li>
   * </ul>
   *
   * <p>When available, the method also includes Camunda BPM trace correlation attributes
   * ({@code X-TRACING-TRACE-ID} and {@code X-TRACING-SPAN-ID}) to enable end-to-end trace
   * correlation between the process engine and external task workers.
   *
   * @param externalTask the external task to create an observation for
   * @return a configured observation ready for execution monitoring
   */
  private Observation createObservation(ExternalTask externalTask) {
    var observation = Observation.createNotStarted("camunda.external.task.handler.execute", observationRegistry)
        .highCardinalityKeyValue("external.task.id", externalTask.getId())
        .highCardinalityKeyValue("process.instance.id", externalTask.getProcessInstanceId())
        .highCardinalityKeyValue("process.definition.id", externalTask.getProcessDefinitionId())
        .highCardinalityKeyValue("worker.id", externalTask.getWorkerId())
        .lowCardinalityKeyValue("topic", externalTask.getTopicName())
        .lowCardinalityKeyValue("process.definition.key", externalTask.getProcessDefinitionKey());

    var businessProcessTraceId = (String) externalTask.getVariable("X-TRACING-TRACE-ID");
    var businessProcessSpanId = (String) externalTask.getVariable("X-TRACING-SPAN-ID");
    if (Objects.nonNull(businessProcessSpanId) && Objects.nonNull(businessProcessTraceId)) {
      observation.highCardinalityKeyValue("camunda.bpm.trace-id", businessProcessTraceId)
          .highCardinalityKeyValue("camunda.bpm.span-id", businessProcessSpanId);
    }
    return observation;
  }
}
