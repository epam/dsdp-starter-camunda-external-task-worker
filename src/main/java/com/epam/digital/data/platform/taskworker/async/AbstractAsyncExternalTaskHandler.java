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

import com.epam.digital.data.platform.storage.context.service.ApplicationContextService;
import com.epam.digital.data.platform.taskworker.config.TaskExecutorProperties;
import com.epam.digital.data.platform.taskworker.handler.AbstractExternalTaskHandler;
import io.micrometer.observation.ObservationRegistry;
import lombok.extern.slf4j.Slf4j;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Abstract base class for asynchronous external task handlers that execute tasks
 * using a configurable thread pool for improved concurrency and resource management.
 *
 * <p>This class extends {@link AbstractExternalTaskHandler} to provide asynchronous
 * task execution capabilities, allowing multiple external tasks to be processed
 * concurrently without blocking the main task polling threads.
 *
 * <p>Key features:
 * <ul>
 *   <li>Configurable thread pool for task execution</li>
 *   <li>Graceful handling of thread pool exhaustion</li>
 *   <li>Automatic resource cleanup on shutdown</li>
 *   <li>Queue monitoring capabilities</li>
 * </ul>
 *
 * <p>When the thread pool is saturated and cannot accept new tasks, the handler
 * automatically unlocks the external task, allowing it to be picked up by other
 * workers or retried later.
 *
 * @see AbstractExternalTaskHandler
 * @see TaskExecutorProperties
 */
@Slf4j
public abstract class AbstractAsyncExternalTaskHandler extends AbstractExternalTaskHandler {

  /**
   * The thread pool executor used for asynchronous task execution.
   */
  private final ThreadPoolExecutor executorService;

  /**
   * Creates a new asynchronous external task handler with the specified configuration.
   *
   * <p>Initializes the thread pool executor based on the provided properties and
   * sets up the handler with the required services for task processing.
   *
   * @param applicationContextService the application context service for variable resolution
   * @param observationRegistry       the registry for distributed tracing observations
   * @param properties                the thread pool configuration properties
   */
  protected AbstractAsyncExternalTaskHandler(
      @NonNull ApplicationContextService applicationContextService,
      @Nullable ObservationRegistry observationRegistry,
      @NonNull TaskExecutorProperties properties) {
    super(applicationContextService, observationRegistry);
    this.executorService = createExecutorService(properties);
  }

  /**
   * Executes the external task asynchronously using the configured thread pool.
   *
   * <p>This method submits the task execution to the thread pool executor. If the
   * thread pool is saturated and cannot accept the task (queue is full), the task
   * is unlocked so it can be picked up by other workers or retried later.
   *
   * <p>The actual task execution logic is delegated to the parent class's
   * {@link AbstractExternalTaskHandler#execute(ExternalTask, ExternalTaskService)}
   * method, which handles tracing, context management, and error handling.
   *
   * @param externalTask        the external task to be executed asynchronously
   * @param externalTaskService the service for interacting with the Camunda engine
   */
  @Override
  public void execute(ExternalTask externalTask, ExternalTaskService externalTaskService) {
    try {
      executorService.submit(() -> super.execute(externalTask, externalTaskService));
    } catch (RejectedExecutionException e) {
      log.warn("Rejected execution of task {}. Unlocking...", externalTask.getId(), e);
      externalTaskService.unlock(externalTask);
    }
  }

  /**
   * Creates and configures a thread pool executor based on the provided properties.
   *
   * <p>The executor is configured with:
   * <ul>
   *   <li>Core and maximum pool sizes for thread management</li>
   *   <li>Queue capacity for task buffering</li>
   *   <li>Thread naming for easier debugging</li>
   *   <li>Keep-alive settings for idle thread management</li>
   *   <li>Graceful shutdown behavior</li>
   * </ul>
   *
   * @param properties the configuration properties for the thread pool
   * @return a fully configured thread pool executor
   */
  private ThreadPoolExecutor createExecutorService(@NonNull TaskExecutorProperties properties) {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(properties.getCorePoolSize());
    executor.setMaxPoolSize(properties.getMaxPoolSize());
    executor.setQueueCapacity(properties.getQueueCapacity());
    executor.setThreadNamePrefix(properties.getThreadNamePrefix());
    executor.setAllowCoreThreadTimeOut(properties.isAllowCoreThreadTimeout());
    executor.setKeepAliveSeconds(properties.getKeepAliveSeconds());
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.initialize();
    return executor.getThreadPoolExecutor();
  }

  /**
   * Gracefully shuts down the thread pool executor when the handler is destroyed.
   *
   * <p>This method is automatically called during Spring bean destruction and
   * initiates an orderly shutdown of the executor, allowing currently executing
   * tasks to complete before terminating the threads.
   */
  @PreDestroy
  public void shutdown() {
    executorService.shutdown();
  }

  /**
   * Returns the remaining capacity of the task execution queue.
   *
   * <p>This method provides insight into the current load of the thread pool
   * by returning how many additional tasks can be queued before the pool
   * starts rejecting new submissions.
   *
   * @return the number of additional tasks that can be queued without blocking
   */
  public int getQueueRemainingCapacity() {
    return executorService.getQueue().remainingCapacity();
  }
}
