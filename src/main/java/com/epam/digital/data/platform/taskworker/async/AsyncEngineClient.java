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
import lombok.Setter;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.OrderingConfig;
import org.camunda.bpm.client.task.impl.ExternalTaskImpl;
import org.camunda.bpm.client.topic.impl.dto.FetchAndLockRequestDto;
import org.camunda.bpm.client.topic.impl.dto.TopicRequestDto;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Enhanced Camunda engine client that extends {@link EngineClient} with asynchronous
 * processing capabilities and Spring application event publishing.
 *
 * <p>This client provides additional functionality for async external task processing:
 * <ul>
 *   <li>Integration with Spring's application event system</li>
 *   <li>Enhanced tracing through {@link TracingRequestExecutor}</li>
 *   <li>Event-driven notifications for task completion</li>
 *   <li>Improved observability for async task workflows</li>
 * </ul>
 *
 * <p>The client publishes {@link AsyncExternalTaskCompletionEvent} events when tasks
 * are completed, enabling decoupled handling of completion logic and monitoring.
 *
 * @see EngineClient
 * @see TracingRequestExecutor
 * @see AsyncExternalTaskCompletionEvent
 */
@Setter
public class AsyncEngineClient extends EngineClient {

  /**
   * Spring application event publisher for broadcasting task completion events.
   */
  private ApplicationEventPublisher applicationEventPublisher;

  /**
   * Creates a new async engine client with event publishing capabilities.
   *
   * @param workerId                  the unique identifier for this worker instance
   * @param maxTasks                  the maximum number of tasks to fetch in a single request
   * @param asyncResponseTimeout      the timeout for asynchronous responses in milliseconds
   * @param baseUrl                   the base URL of the Camunda engine REST API
   * @param engineInteraction         the request executor for HTTP communication
   * @param usePriority               whether to use task priority for fetching
   * @param orderingConfig            the configuration for task ordering
   */
  public AsyncEngineClient(String workerId, int maxTasks, Long asyncResponseTimeout, String baseUrl,
                           TracingRequestExecutor engineInteraction, boolean usePriority,
                           OrderingConfig orderingConfig) {
    super(workerId, maxTasks, asyncResponseTimeout, baseUrl, engineInteraction, usePriority, orderingConfig);
  }

  /**
   * Fetches and locks external tasks from the specified topics.
   *
   * <p>This method overrides the parent implementation to provide direct access
   * to the fetch and lock functionality, ensuring proper task count limits
   * and maintaining compatibility with the async processing workflow.
   *
   * @param topics   the list of topic requests specifying which tasks to fetch
   * @param maxTasks the maximum number of tasks to fetch (limited by client's maxTasks)
   * @return a list of fetched and locked external tasks
   */
  public List<ExternalTask> fetchAndLock(List<TopicRequestDto> topics, int maxTasks) {
    maxTasks = Math.min(maxTasks, this.maxTasks);
    FetchAndLockRequestDto payload = new FetchAndLockRequestDto(workerId, maxTasks, asyncResponseTimeout,
        topics, usePriority, orderingConfig);

    String resourceUrl = getBaseUrl() + FETCH_AND_LOCK_RESOURCE_PATH;
    ExternalTask[] externalTasks = engineInteraction().postRequest(resourceUrl, payload, ExternalTaskImpl[].class);
    return Arrays.asList(externalTasks);
  }

  /**
   * Returns the engine interaction request executor cast to {@link TracingRequestExecutor}.
   *
   * <p>This method provides typed access to the tracing-enhanced request executor,
   * enabling access to distributed tracing features and observability capabilities.
   *
   * @return the tracing request executor instance
   */
  public TracingRequestExecutor engineInteraction() {
    return (TracingRequestExecutor) engineInteraction;
  }

  /**
   * Completes an external task and publishes a completion event.
   *
   * <p>This method extends the parent's task completion functionality by
   * publishing an {@link AsyncExternalTaskCompletionEvent} after the task
   * is successfully completed. This enables decoupled handling of completion
   * logic and provides hooks for monitoring and additional processing.
   *
   * @param taskId         the unique identifier of the task to complete
   * @param variables      the process variables to set upon task completion
   * @param localVariables the local variables to set for the task scope
   */
  @Override
  public void complete(String taskId, Map<String, Object> variables, Map<String, Object> localVariables) {
    super.complete(taskId, variables, localVariables);

    applicationEventPublisher.publishEvent(new AsyncExternalTaskCompletionEvent(this));
  }
}
