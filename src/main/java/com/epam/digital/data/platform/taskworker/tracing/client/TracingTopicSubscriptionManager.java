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

import io.micrometer.core.instrument.Metrics;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.topic.impl.TopicSubscriptionManager;
import org.camunda.bpm.client.topic.impl.dto.FetchAndLockResponseDto;
import org.camunda.bpm.client.topic.impl.dto.TopicRequestDto;
import org.camunda.bpm.client.variable.impl.TypedValues;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Enhanced topic subscription manager that extends Camunda's {@link TopicSubscriptionManager}
 * with distributed tracing and metrics collection capabilities using Micrometer.
 *
 * <p>This class provides observability features for external task fetching operations by:
 * <ul>
 *   <li>Instrumenting fetch and lock operations with distributed tracing</li>
 *   <li>Collecting metrics on fetched tasks grouped by topic names</li>
 *   <li>Adding high cardinality key-value pairs to observations for detailed monitoring</li>
 * </ul>
 *
 * <p>The tracing integration helps track the performance and behavior of external task
 * workers in distributed systems, while metrics provide insights into task processing
 * patterns across different topics.
 */
public class TracingTopicSubscriptionManager extends TopicSubscriptionManager {

  /**
   * The observation registry used for creating and managing distributed tracing observations.
   */
  private final ObservationRegistry observationRegistry;

  /**
   * Constructs a new TracingTopicSubscriptionManager with tracing capabilities.
   *
   * @param engineClient        the Camunda engine client for communicating with the process engine
   * @param typedValues         the typed values handler for processing task variables
   * @param clientLockDuration  the duration in milliseconds for which tasks should be locked
   * @param observationRegistry the registry for managing distributed tracing observations
   */
  public TracingTopicSubscriptionManager(EngineClient engineClient, TypedValues typedValues,
                                         long clientLockDuration, ObservationRegistry observationRegistry) {
    super(engineClient, typedValues, clientLockDuration);
    this.observationRegistry = observationRegistry;
    this.externalTaskService = new TracingExternalTaskService(engineClient, observationRegistry);
  }

  /**
   * Acquires external tasks from subscribed topics with distributed tracing instrumentation.
   *
   * <p>This method wraps the parent's acquire operation in a tracing observation named
   * "camunda.external.task.worker.fetch.and.lock.hops" to monitor the overall task
   * acquisition process performance and timing.
   *
   * @see TopicSubscriptionManager#acquire()
   */
  @Override
  protected void acquire() {
    Observation.createNotStarted("camunda.external.task.worker.fetch.and.lock.hops", observationRegistry)
        .observe(super::acquire);
  }

  /**
   * Fetches and locks external tasks for the specified topic subscriptions with tracing and metrics.
   *
   * <p>This method instruments the fetch and lock operation with distributed tracing using the
   * observation name "camunda.external.task.worker.fetch.and.lock.requests". It also collects
   * metrics on the number of fetched tasks per topic.
   *
   * @param subscriptions list of topic subscription requests containing topic names and configuration
   * @return the response containing fetched and locked external tasks
   * @see TopicSubscriptionManager#fetchAndLock(List)
   */
  @Override
  protected FetchAndLockResponseDto fetchAndLock(List<TopicRequestDto> subscriptions) {
    return Observation.createNotStarted("camunda.external.task.worker.fetch.and.lock.requests", observationRegistry)
        .observe(() -> internalObserve(subscriptions));
  }

  /**
   * Internal method that executes the fetch and lock operation while adding observability features.
   *
   * <p>This method:
   * <ul>
   *   <li>Executes the actual fetch and lock operation</li>
   *   <li>Registers metrics counters for locked tasks by topic</li>
   *   <li>Adds high cardinality key-value pairs to the current observation</li>
   * </ul>
   *
   * @param subscriptions list of topic subscription requests
   * @return the response containing fetched and locked external tasks
   */
  private FetchAndLockResponseDto internalObserve(List<TopicRequestDto> subscriptions) {
    var response = executeFetchAndLock(subscriptions);
    registerLockedTasksCounter(response);
    if (observationRegistry !=null) {
      Objects.requireNonNull(observationRegistry.getCurrentObservation())
          .highCardinalityKeyValue("camunda.bpm.worker.fetched.tasks",
              String.valueOf(response.getExternalTasks().size()));
    }
    return response;
  }

  /**
   * Executes the actual fetch and lock operation by delegating to the parent implementation.
   *
   * <p>This method is separated to allow for potential future customization of the
   * fetch and lock behavior while maintaining the observability wrapper.
   *
   * @param subscriptions list of topic subscription requests
   * @return the response containing fetched and locked external tasks
   * @see TopicSubscriptionManager#fetchAndLock(List)
   */
  protected FetchAndLockResponseDto executeFetchAndLock(List<TopicRequestDto> subscriptions) {
    return super.fetchAndLock(subscriptions);
  }

  /**
   * Registers Micrometer counter metrics for the number of locked tasks grouped by topic name.
   *
   * <p>This method analyzes the fetch and lock response and creates counter metrics with
   * the name "camunda.external.task.worker.fetched.tasks" and a "topic" tag indicating
   * the topic name. This enables monitoring of task processing patterns across different
   * business processes and topics.
   *
   * @param response the fetch and lock response containing external tasks
   */
  private void registerLockedTasksCounter(FetchAndLockResponseDto response) {
    var lockedTasks = response.getExternalTasks().stream().collect(
        Collectors.groupingBy(
            ExternalTask::getTopicName,
            Collectors.counting()
        )
    );
    lockedTasks.forEach((topicName, count) ->
      Metrics.counter("camunda.external.task.worker.fetched.tasks", "topic", topicName).increment(count));
  }
}
