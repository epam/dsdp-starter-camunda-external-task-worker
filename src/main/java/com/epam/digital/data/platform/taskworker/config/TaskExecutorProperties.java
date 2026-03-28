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

package com.epam.digital.data.platform.taskworker.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for the task executor thread pool used in external task processing.
 *
 * <p>These properties control the behavior and sizing of the thread pool that executes
 * external tasks, allowing fine-tuning of concurrency and resource utilization.
 *
 * <p>Properties are bound from the {@code concurrency-config} configuration prefix
 * and provide sensible defaults for typical workloads.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "concurrency-config")
public class TaskExecutorProperties {

  private static final int DEFAULT_CORE_POOL_SIZE = 5;
  private static final int DEFAULT_MAX_POOL_SIZE = 10;
  private static final int DEFAULT_QUEUE_CAPACITY = 25;
  private static final int DEFAULT_KEEP_ALIVE_SECONDS = 60;

  /**
   * The core number of threads to keep in the pool, even if idle (default: 5).
   */
  private int corePoolSize = DEFAULT_CORE_POOL_SIZE;

  /**
   * The maximum number of threads allowed in the pool (default: 10).
   */
  private int maxPoolSize = DEFAULT_MAX_POOL_SIZE;

  /**
   * The capacity of the queue holding tasks before they are executed (default: 25).
   */
  private int queueCapacity = DEFAULT_QUEUE_CAPACITY;

  /**
   * The prefix used for naming threads created by the executor (default: "task-exec-").
   */
  private String threadNamePrefix = "task-exec-";

  /**
   * Whether core threads are allowed to time out and terminate when idle (default: false).
   */
  private boolean allowCoreThreadTimeout = false;

  /**
   * The time in seconds that excess idle threads wait for new tasks before terminating (default: 60).
   */
  private int keepAliveSeconds = DEFAULT_KEEP_ALIVE_SECONDS;
}
