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

package com.epam.digital.data.platform.taskworker.context;

import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Thread-local holder for the current external task and service being processed.
 *
 * <p>Provides thread-safe storage for external task context during task execution.
 * Each thread maintains its own isolated task context, preventing interference
 * between concurrent task processing.
 *
 * <p><strong>Usage Pattern:</strong>
 * <ol>
 *   <li>Set context: {@code setExternalTask(task, service)}</li>
 *   <li>Access during processing: {@code getExternalTask()}</li>
 *   <li>Clean up: {@code removeExternalTask()}</li>
 * </ol>
 *
 * <p><strong>Important:</strong> Always call {@code removeExternalTask()} after
 * task processing to prevent memory leaks in thread pool environments.
 */
public final class ExternalTaskHolder {

  /**
   * Thread-local storage for the current external task.
   */
  private static final ThreadLocal<ExternalTask> EXTERNAL_TASK_THREAD_LOCAL = new ThreadLocal<>();

  /**
   * Thread-local storage for the current external task service.
   */
  private static final ThreadLocal<ExternalTaskService> EXTERNAL_TASK_SERVICE_THREAD_LOCAL = new ThreadLocal<>();

  /**
   * Private constructor to prevent instantiation of this utility class.
   */
  private ExternalTaskHolder() {
    // Utility class should not be instantiated
  }

  /**
   * Retrieves the current external task from thread-local storage.
   *
   * @return the current external task, or {@code null} if none is set
   */
  @Nullable
  public static ExternalTask getExternalTask() {
    return EXTERNAL_TASK_THREAD_LOCAL.get();
  }

  /**
   * Retrieves the current external task from thread-local storage, throwing an exception if not available.
   *
   * @return the current external task, never {@code null}
   * @throws IllegalStateException if no external task is available in the current context
   */
  @NonNull
  public static ExternalTask getExternalTaskOrThrow() {
    var externalTask = EXTERNAL_TASK_THREAD_LOCAL.get();

    if (externalTask == null) {
      throw new IllegalStateException("No external task available in the current context");
    }

    return externalTask;
  }

  /**
   * Retrieves the current external task service from thread-local storage.
   *
   * @return the current external task service, or {@code null} if none is set
   */
  @Nullable
  public static ExternalTaskService getExternalTaskService() {
    return EXTERNAL_TASK_SERVICE_THREAD_LOCAL.get();
  }

  /**
   * Sets the current external task and service in thread-local storage.
   *
   * @param externalTaskEvent   the external task to store for the current thread
   * @param externalTaskService the external task service to store for the current thread
   */
  public static void setExternalTask(
      @NonNull ExternalTask externalTaskEvent, @NonNull ExternalTaskService externalTaskService) {
    EXTERNAL_TASK_THREAD_LOCAL.set(externalTaskEvent);
    EXTERNAL_TASK_SERVICE_THREAD_LOCAL.set(externalTaskService);
  }

  /**
   * Removes the current external task and service from thread-local storage.
   *
   * <p>This method should always be called after task processing to prevent
   * memory leaks in thread pool environments.
   */
  public static void removeExternalTask() {
    EXTERNAL_TASK_THREAD_LOCAL.remove();
    EXTERNAL_TASK_SERVICE_THREAD_LOCAL.remove();
  }
}
