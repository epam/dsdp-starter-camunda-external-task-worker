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

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.impl.ExternalTaskServiceImpl;

import java.util.Map;

/**
 * Enhanced external task service that extends Camunda's {@link ExternalTaskServiceImpl}
 * with distributed tracing and observability capabilities using Micrometer observations.
 *
 * <p>This class provides comprehensive observability for external task lifecycle operations
 * by instrumenting task completion, failure handling, and BPMN error handling with distributed
 * tracing. Each operation is wrapped in a tracing observation with relevant contextual
 * information for monitoring and troubleshooting.
 *
 * <p>Key observability features include:
 * <ul>
 *   <li>Distributed tracing for task completion operations</li>
 *   <li>Comprehensive failure tracking with error details and retry information</li>
 *   <li>BPMN error handling instrumentation</li>
 *   <li>High and low cardinality tagging for efficient querying and detailed analysis</li>
 *   <li>Worker and task identification for correlation across distributed systems</li>
 * </ul>
 *
 * <p>The tracing observations enable monitoring of:
 * <ul>
 *   <li>Task processing performance and throughput</li>
 *   <li>Error patterns and failure rates across topics</li>
 *   <li>Worker behavior and load distribution</li>
 *   <li>End-to-end task lifecycle visibility</li>
 * </ul>
 *
 * @see ExternalTaskServiceImpl
 */
public class TracingExternalTaskService extends ExternalTaskServiceImpl {

  private static final String TOPIC_KEY = "topic";
  private static final String WORKER_ID_KEY = "worker.id";
  public static final String ERROR_MESSAGE_KEY = "error-message";
  public static final String EXTERNAL_TASK_ID_KEY = "external.task.id";

  /**
   * The observation registry used for creating and managing distributed tracing observations.
   */
  private final ObservationRegistry observationRegistry;

  /**
   * Constructs a new TracingExternalTaskService with distributed tracing capabilities.
   *
   * @param engineClient        the Camunda engine client for communicating with the process engine
   * @param observationRegistry the registry for managing distributed tracing observations
   */
  public TracingExternalTaskService(EngineClient engineClient, ObservationRegistry observationRegistry) {
    super(engineClient);
    this.observationRegistry = observationRegistry;
  }

  /**
   * Completes an external task with distributed tracing instrumentation.
   *
   * <p>This method wraps the task completion operation in a tracing observation named
   * "camunda.external.task.worker.complete.task" to monitor task completion performance
   * and provide visibility into successful task processing.
   *
   * <p>The observation includes the following contextual information:
   * <ul>
   *   <li>{@code external.task.id} (high cardinality) - Unique task identifier for detailed tracking</li>
   *   <li>{@code worker.id} (high cardinality) - Worker identifier for load distribution analysis</li>
   *   <li>{@code topic} (low cardinality) - Topic name for efficient aggregation and filtering</li>
   * </ul>
   *
   * @param externalTask   the external task to complete
   * @param variables      the process variables to set upon task completion
   * @param localVariables the local variables to set for the task scope
   * @throws RuntimeException if the task completion fails
   * @see ExternalTaskServiceImpl#complete(String, Map, Map)
   */
  @Override
  public void complete(ExternalTask externalTask, Map<String, Object> variables, Map<String, Object> localVariables) {
    Observation.createNotStarted("camunda.external.task.worker.complete.task", this.observationRegistry)
        .highCardinalityKeyValue(EXTERNAL_TASK_ID_KEY, externalTask.getId())
        .highCardinalityKeyValue(WORKER_ID_KEY, this.engineClient.getWorkerId())
        .lowCardinalityKeyValue(TOPIC_KEY, externalTask.getTopicName())
        .observe(() -> super.complete(externalTask.getId(), variables, localVariables));
  }

  /**
   * Handles external task failures with comprehensive tracing and error tracking.
   *
   * <p>This method wraps the failure handling operation in a tracing observation named
   * "camunda.external.task.worker.handle.failure" to monitor error patterns, retry
   * behavior, and failure rates across different topics and workers.
   *
   * <p>The observation includes detailed failure context:
   * <ul>
   *   <li>{@code external.task.id} (high cardinality) - Unique task identifier for error correlation</li>
   *   <li>{@code worker.id} (high cardinality) - Worker identifier for failure pattern analysis</li>
   *   <li>{@code error-message} (high cardinality) - Error message for detailed troubleshooting</li>
   *   <li>{@code retries} (high cardinality) - Remaining retry count for retry pattern analysis</li>
   *   <li>{@code topic} (low cardinality) - Topic name for error aggregation by business process</li>
   * </ul>
   *
   * @param externalTask the external task that failed
   * @param errorMessage the error message describing the failure
   * @param errorDetails detailed error information for debugging
   * @param retries      the number of retries remaining for this task
   * @param retryTimeout the timeout before the next retry attempt
   * @throws RuntimeException if the failure handling operation fails
   * @see ExternalTaskServiceImpl#handleFailure(String, String, String, int, long)
   */
  @Override
  public void handleFailure(ExternalTask externalTask, String errorMessage, String errorDetails, int retries,
                            long retryTimeout) {
    Observation.createNotStarted("camunda.external.task.worker.handle.failure", this.observationRegistry)
        .highCardinalityKeyValue(EXTERNAL_TASK_ID_KEY, externalTask.getId())
        .highCardinalityKeyValue(WORKER_ID_KEY, this.engineClient.getWorkerId())
        .highCardinalityKeyValue(ERROR_MESSAGE_KEY, errorMessage)
        .highCardinalityKeyValue("retries", String.valueOf(retries))
        .lowCardinalityKeyValue(TOPIC_KEY, externalTask.getTopicName())
        .observe(() -> super.handleFailure(externalTask.getId(), errorMessage, errorDetails, retries, retryTimeout));
  }

  /**
   * Handles BPMN errors for external tasks with distributed tracing instrumentation.
   *
   * <p>This method wraps BPMN error handling in a tracing observation named
   * "camunda.external.task.worker.handle.bpmn.error" to monitor business error patterns
   * and provide visibility into expected error scenarios within business processes.
   *
   * <p>BPMN errors represent expected business exceptions that can be caught and handled
   * by the process definition, unlike technical failures handled by {@link #handleFailure}.
   *
   * <p>The observation includes BPMN error context:
   * <ul>
   *   <li>{@code external-task.id} (high cardinality) - Unique task identifier for error correlation</li>
   *   <li>{@code worker.id} (high cardinality) - Worker identifier for error pattern analysis</li>
   *   <li>{@code error-message} (high cardinality) - BPMN error message for business context</li>
   *   <li>{@code topic} (low cardinality) - Topic name for business error aggregation</li>
   * </ul>
   *
   * @param externalTask the external task that encountered a BPMN error
   * @param errorCode    the BPMN error code that identifies the business error type
   * @param errorMessage the error message describing the business error
   * @param variables    the process variables to set when throwing the BPMN error
   * @throws RuntimeException if the BPMN error handling operation fails
   * @see ExternalTaskServiceImpl#handleBpmnError(String, String, String, Map)
   */
  @Override
  public void handleBpmnError(ExternalTask externalTask, String errorCode,
                              String errorMessage, Map<String, Object> variables) {
    Observation.createNotStarted("camunda.external.task.worker.handle.bpmn.error", observationRegistry)
        .highCardinalityKeyValue("external-task.id", externalTask.getId())
        .highCardinalityKeyValue(WORKER_ID_KEY, this.engineClient.getWorkerId())
        .highCardinalityKeyValue(ERROR_MESSAGE_KEY, errorMessage)
        .lowCardinalityKeyValue(TOPIC_KEY, externalTask.getTopicName())
        .observe(() -> super.handleBpmnError(externalTask.getId(), errorCode, errorMessage, variables));
  }
}
