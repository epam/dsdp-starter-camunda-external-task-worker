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

import com.epam.digital.data.platform.taskworker.tracing.client.TracingTopicSubscriptionManager;
import io.micrometer.observation.ObservationRegistry;
import org.camunda.bpm.client.impl.EngineClientException;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.topic.impl.dto.FetchAndLockResponseDto;
import org.camunda.bpm.client.topic.impl.dto.TopicRequestDto;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.springframework.context.event.EventListener;

import java.util.List;

/**
 * Asynchronous topic subscription manager that extends {@link TracingTopicSubscriptionManager}
 * with intelligent task fetching based on thread pool capacity and event-driven resumption.
 *
 * <p>This subscription manager optimizes task fetching for asynchronous processing scenarios by:
 * <ul>
 *   <li>Fetching only as many tasks as can be processed by available threads</li>
 *   <li>Preventing thread pool saturation and task queue overflow</li>
 *   <li>Automatically resuming task fetching when tasks are completed</li>
 *   <li>Maintaining all distributed tracing and observability features</li>
 * </ul>
 *
 * <p>The manager integrates with Spring's application event system to receive
 * {@link AsyncExternalTaskCompletionEvent} notifications and dynamically adjust
 * task fetching behavior based on actual processing capacity.
 *
 * <p><strong>Capacity-Based Fetching:</strong>
 * <p>Unlike traditional subscription managers that fetch a fixed number of tasks,
 * this implementation queries the async task handler's thread pool to determine
 * available capacity and fetches only that many tasks, preventing resource exhaustion.
 *
 * @see TracingTopicSubscriptionManager
 * @see AsyncEngineClient
 * @see AbstractAsyncExternalTaskHandler
 * @see AsyncExternalTaskCompletionEvent
 */
public class AsyncTopicSubscriptionManager extends TracingTopicSubscriptionManager {

  /**
   * Creates a new async topic subscription manager with the specified configuration.
   *
   * @param engineClient        the async engine client for task fetching and processing
   * @param typedValues         the typed values handler for variable processing
   * @param clientLockDuration  the duration for which tasks should be locked
   * @param observationRegistry the registry for distributed tracing observations
   */
  public AsyncTopicSubscriptionManager(AsyncEngineClient engineClient, TypedValues typedValues,
                                       long clientLockDuration, ObservationRegistry observationRegistry) {
    super(engineClient, typedValues, clientLockDuration, observationRegistry);
  }

  /**
   * Executes fetch and lock operations with capacity-aware task limiting.
   *
   * <p>This method overrides the parent implementation to provide intelligent
   * task fetching based on the available capacity in the async task handler's
   * thread pool. The process:
   * <ol>
   *   <li>Checks the remaining queue capacity of the task handler thread pool</li>
   *   <li>If no capacity is available, returns an empty response to avoid overwhelming the system</li>
   *   <li>Fetches only as many tasks as can be accommodated by the available capacity</li>
   *   <li>Handles engine client exceptions gracefully with appropriate logging</li>
   * </ol>
   *
   * <p>This approach prevents thread pool saturation and ensures optimal resource
   * utilization by matching task acquisition to actual processing capacity.
   *
   * @param subscriptions the list of topic subscription requests
   * @return a response containing fetched tasks limited by available capacity
   */
  @Override
  protected FetchAndLockResponseDto executeFetchAndLock(List<TopicRequestDto> subscriptions) {
    var maxTasks = externalTaskHandler().getQueueRemainingCapacity();
    if (maxTasks == 0) {
      return new FetchAndLockResponseDto(List.of());
    }

    List<ExternalTask> externalTasks;
    try {
      externalTasks = engineClient().fetchAndLock(subscriptions, maxTasks);
    } catch (EngineClientException ex) {
      return new FetchAndLockResponseDto(LOG.handledEngineClientException("fetching and locking task", ex));
    }

    return new FetchAndLockResponseDto(externalTasks);
  }

  /**
   * Returns the engine client cast to {@link AsyncEngineClient}.
   *
   * <p>Provides typed access to the async-specific engine client functionality,
   * including event publishing and enhanced task processing capabilities.
   *
   * @return the async engine client instance
   */
  protected AsyncEngineClient engineClient() {
    return (AsyncEngineClient) engineClient;
  }

  /**
   * Returns the first available async external task handler for capacity checking.
   *
   * <p><strong>Note:</strong> This implementation currently returns the first handler
   * found in the collection. Future versions should be enhanced to support
   * topic-specific handler selection when multiple handlers are registered
   * for different topics.
   *
   * @return the async external task handler for capacity monitoring
   * @throws java.util.NoSuchElementException if no async task handlers are registered
   */
  protected AbstractAsyncExternalTaskHandler externalTaskHandler() {
    return (AbstractAsyncExternalTaskHandler) externalTaskHandlers.values().stream().findFirst().orElseThrow();
  }

  /**
   * Handles async task completion events by resuming task fetching operations.
   *
   * <p>This event listener is automatically invoked when an {@link AsyncExternalTaskCompletionEvent}
   * is published, indicating that a task has been completed and thread pool capacity
   * may be available for processing additional tasks.
   *
   * <p>The method calls {@link #resume()} to trigger another fetch and lock cycle,
   * enabling dynamic adjustment of task fetching based on actual completion events
   * rather than fixed polling intervals.
   *
   * @param event the async external task completion event
   */
  @EventListener
  public void handleAsyncEngineCompletion(AsyncExternalTaskCompletionEvent event) {
    resume();
  }
}
