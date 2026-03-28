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

import org.camunda.bpm.client.spring.boot.starter.impl.PropertiesAwareSpringTopicSubscription;

import java.util.ArrayList;

/**
 * Enhanced Spring topic subscription that extends {@link PropertiesAwareSpringTopicSubscription}
 * with distributed tracing variable support for Camunda external task processing.
 *
 * <p>This class automatically includes distributed tracing identifiers as variables in external
 * task subscriptions, enabling trace context propagation across process boundaries. The tracing
 * variables are essential for maintaining observability in distributed systems where external
 * tasks are processed by separate worker applications.
 *
 * <p>The following tracing variables are automatically added to all topic subscriptions:
 * <ul>
 *   <li>{@code X-TRACING-TRACE-ID} - The unique trace identifier for request correlation</li>
 *   <li>{@code X-TRACING-SPAN-ID} - The span identifier for detailed operation tracking</li>
 * </ul>
 *
 * <p>These variables enable external task workers to:
 * <ul>
 *   <li>Continue existing trace contexts when processing tasks</li>
 *   <li>Correlate task execution with the originating business process</li>
 *   <li>Maintain end-to-end observability across service boundaries</li>
 * </ul>
 *
 * @see PropertiesAwareSpringTopicSubscription
 */
public class TracingSpringTopicSubscription extends PropertiesAwareSpringTopicSubscription {

  /**
   * Merges subscription configuration with properties while automatically adding distributed
   * tracing variables to the variable names list.
   *
   * <p>This method extends the parent's property merging functionality by ensuring that
   * distributed tracing identifiers are always available as variables in external task
   * subscriptions. The tracing variables are added only if the subscription already has
   * a variable names configuration, preserving the original subscription intent.
   *
   * <p>The method performs the following operations:
   * <ol>
   *   <li>Calls the parent implementation to merge base subscription properties</li>
   *   <li>Retrieves the current variable names configuration</li>
   *   <li>If variable names exist, creates a new mutable list containing existing variables</li>
   *   <li>Adds {@code X-TRACING-TRACE-ID} and {@code X-TRACING-SPAN-ID} to the list</li>
   *   <li>Updates the subscription configuration with the enhanced variable names list</li>
   * </ol>
   *
   * <p><strong>Note:</strong> If the subscription configuration does not specify any variable
   * names (i.e., {@code variableNames} is null), the tracing variables are not added. This
   * preserves the original behavior where subscriptions without explicit variable configuration
   * receive all available variables.
   *
   * @see PropertiesAwareSpringTopicSubscription#mergeSubscriptionWithProperties()
   */
  @Override
  protected void mergeSubscriptionWithProperties() {
    super.mergeSubscriptionWithProperties();

    var variableNames = getSubscriptionConfiguration().getVariableNames();

    if (variableNames != null) {
      variableNames = new ArrayList<>(getSubscriptionConfiguration().getVariableNames());

      variableNames.add("X-TRACING-TRACE-ID");
      variableNames.add("X-TRACING-SPAN-ID");

      getSubscriptionConfiguration().setVariableNames(variableNames);
    }
  }
}
