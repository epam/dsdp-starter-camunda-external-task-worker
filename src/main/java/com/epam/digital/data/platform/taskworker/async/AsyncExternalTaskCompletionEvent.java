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

import org.springframework.context.ApplicationEvent;

/**
 * Spring application event published when an asynchronous external task is completed.
 *
 * <p>This event is fired by {@link AsyncEngineClient} after successfully completing
 * an external task, enabling decoupled handling of task completion logic and
 * providing hooks for monitoring, metrics collection, and additional processing.
 *
 * <p>Event listeners can use this notification to:
 * <ul>
 *   <li>Update metrics and monitoring dashboards</li>
 *   <li>Trigger follow-up processing or cleanup operations</li>
 *   <li>Log completion events for auditing purposes</li>
 *   <li>Notify other system components of task completion</li>
 * </ul>
 *
 * @see ApplicationEvent
 * @see AsyncEngineClient
 */
public class AsyncExternalTaskCompletionEvent extends ApplicationEvent {

  public AsyncExternalTaskCompletionEvent(Object source) {
    super(source);
  }
}
