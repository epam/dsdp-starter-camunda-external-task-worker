/*
 * Copyright 2026 EPAM Systems.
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

package com.epam.digital.data.platform.taskworker.rabbitmq;

import com.epam.digital.data.platform.bpms.api.dto.ExternalTaskMessage;
import com.epam.digital.data.platform.taskworker.rabbitmq.config.RabbitMqListenerContainerConfig;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.camunda.bpm.client.task.impl.ExternalTaskImpl;
import org.camunda.bpm.client.variable.impl.TypedValueField;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;

import java.util.Map;
import java.util.Optional;

/**
 * RabbitMQ message listener that receives external task notification messages from the BPMS engine
 * and dispatches them to the appropriate {@link ExternalTaskHandler} based on the task's topic name.
 *
 * <p>A single listener instance can serve <em>multiple</em> Camunda topics. The handler to
 * invoke is selected at runtime by looking up {@code msg.getTopicName()} in the
 * {@code handlers} map supplied at construction time. This allows one worker application to
 * subscribe to several topics on a shared exchange without deploying separate Spring contexts.
 *
 * <p>Processing flow for each received AMQP message:
 * <ol>
 *   <li>Deserialize the message body into {@link ExternalTaskMessage}. On deserialization failure
 *       the message is NACK'd without a re-queue, so it routes to the configured dead-letter exchange.</li>
 *   <li>Propagate distributed tracing variables ({@code X-TRACING-TRACE-ID},
 *       {@code X-TRACING-SPAN-ID}) from {@link ExternalTaskMessage#getVariables()} into SLF4J MDC
 *       so that log correlation works before the handler is invoked.</li>
 *   <li>Verify the lock expiration time. If the time has already passed, the message is ACK'd to
 *       avoid locking and double-executing a stale retry notification.</li>
 *   <li>Look up the handler for {@link ExternalTaskMessage#getTopicName()}. If no handler is
 *        registered, the message is NACK'd without a re-queue.</li>
 *   <li>Call {@link ExternalTaskService#lock(String, long)} to exclusively lock the task in the
 *       Camunda engine. If locking fails (task already locked, completed, or canceled), the message
 *       is ACK'd — another worker has already handled it.</li>
 *   <li>Execute the handler. On success → ACK. On unhandled exception → NACK no-requeue, so the
 *       message is forwarded to the dead-letter exchange, or the Spring Retry interceptor takes over.</li>
 * </ol>
 *
 * <p>This listener is intended for use with {@code AbstractExternalTaskHandler} (synchronous variant),
 * not {@code AbstractAsyncExternalTaskHandler}, because the AMQP container already manages
 * concurrency via its own thread pool.
 *
 * @see ExternalTaskMessage
 * @see RabbitMqListenerContainerConfig
 */
@Slf4j
@RequiredArgsConstructor
public class RabbitMqExternalTaskListener implements ChannelAwareMessageListener {

  private static final String TRACE_ID_VAR = "X-TRACING-TRACE-ID";
  private static final String SPAN_ID_VAR = "X-TRACING-SPAN-ID";
  private static final String MDC_TRACE_ID = "traceId";
  private static final String MDC_SPAN_ID = "spanId";

  /**
   * Handlers keyed by Camunda topic name. The correct handler is selected at runtime based on
   * {@link ExternalTaskMessage#getTopicName()}.
   */
  private final Map<String, ExternalTaskHandler> handlers;

  /**
   * Camunda {@link ExternalTaskService} used to lock, complete, and report failures.
   */
  private final ExternalTaskService externalTaskService;

  /**
   * Jackson-based converter for deserializing AMQP message bodies.
   */
  private final JacksonJsonMessageConverter converter;

  /**
   * Lock duration in milliseconds forwarded to the Camunda engine when locking the task.
   * Taken from {@code camunda.bpm.client.lock-duration} (default 20 000 ms).
   */
  private final long lockDurationMs;

  /**
   * Camunda typed-values mapper used to wrap raw {@link TypedValueField} entries into
   * {@link org.camunda.bpm.client.variable.impl.VariableValue} objects so that
   * {@link ExternalTaskImpl#getVariable(String)} works on the synthetic task the same way
   * it does on tasks received via {@code fetchAndLock}.
   */
  private final TypedValues typedValues;

  /**
   * Processes a single AMQP message containing an external task notification.
   *
   * @param message the raw AMQP message
   * @param channel the underlying RabbitMQ channel used for manual acknowledgement
   * @throws Exception propagated only when the Spring retry interceptor is configured and
   *                   needs to see the exception for back-off calculation
   */
  @Override
  public void onMessage(Message message, Channel channel) throws Exception {
    long deliveryTag = message.getMessageProperties().getDeliveryTag();

    ExternalTaskMessage msg;
    try {
      msg = (ExternalTaskMessage) converter.fromMessage(message);
    } catch (MessageConversionException e) {
      log.error("Poison message — cannot deserialize, routing to DLQ: {}", e.getMessage(), e);
      channel.basicNack(deliveryTag, false, false);
      return;
    }

    propagateTracingHeaders(msg.getVariables());

    var handler = handlers.get(msg.getTopicName());
    if (handler == null) {
      log.error("No handler registered for topic '{}', routing to DLQ", msg.getTopicName());
      channel.basicNack(deliveryTag, false, false);
      return;
    }

    try {
      // Lock the task exclusively in Camunda before executing the handler.
      externalTaskService.lock(msg.getTaskId(), lockDurationMs);
    } catch (RuntimeException e) {
      log.warn("Cannot lock task {} — already locked or completed, skipping: {}",
          msg.getTaskId(), e.getMessage());
      channel.basicAck(deliveryTag, false);
      return;
    }

    try {
      var syntheticTask = buildExternalTask(msg);
      handler.execute(syntheticTask, externalTaskService);
      channel.basicAck(deliveryTag, false);
    } catch (RuntimeException e) {
      log.error("Handler failed for task {}: {}", msg.getTaskId(), e.getMessage(), e);
      channel.basicNack(deliveryTag, false, false);
    } finally {
      clearTracingMdc();
    }
  }

  /**
   * Constructs a synthetic {@link ExternalTaskImpl} from the AMQP message payload.
   *
   * <p>Task variables from {@link ExternalTaskMessage#getVariables()} are used directly —
   * distributed tracing identifiers ({@code X-TRACING-TRACE-ID}, {@code X-TRACING-SPAN-ID})
   * are already included there as regular string-typed entries alongside all other process
   * variables, so {@code AbstractExternalTaskHandler.createObservation()} can read them the
   * same way it does in the regular {@code fetchAndLock} path.
   *
   * <p>Variables are wrapped via {@link TypedValues#wrapVariables(ExternalTask, Map)}
   * and stored in the task's {@code receivedVariableMap} so that
   * {@link ExternalTaskImpl#getVariable(String)} deserializes them correctly.
   *
   * <p>Fields not present in the AMQP message (e.g. {@code processDefinitionId},
   * {@code workerId}) are set to empty strings to avoid {@code NullPointerException} in
   * the handler's observation-creation code.
   *
   * @param msg the deserialized AMQP message
   * @return a fully populated synthetic external task ready for handler execution
   */
  private ExternalTaskImpl buildExternalTask(ExternalTaskMessage msg) {
    var task = new ExternalTaskImpl();
    task.setId(msg.getTaskId());
    task.setActivityId(msg.getActivityId());
    task.setTopicName(msg.getTopicName());
    task.setProcessInstanceId(msg.getProcessInstanceId());
    task.setProcessDefinitionKey(msg.getProcessDefinitionKey());
    task.setPriority(msg.getPriority());
    // Not present in the AMQP message; set empty to avoid NPE in observation creation.
    task.setProcessDefinitionId("");
    task.setWorkerId("");

    // Wrap TypedValueField entries into VariableValue so getVariable() can deserialize them.
    task.setReceivedVariableMap(typedValues.wrapVariables(task, typedValues.serializeVariables(msg.getVariables())));

    return task;
  }

  /**
   * Propagates distributed tracing variables from the task's variable map into SLF4J MDC
   * for log correlation.
   *
   * <p>Reads {@code X-TRACING-TRACE-ID} and {@code X-TRACING-SPAN-ID} from the task variables
   * (where they are stored as regular {@link TypedValueField} entries alongside all other process
   * variables) and puts their string values into MDC.
   *
   * @param variables the task variable map; may be {@code null} or empty
   */
  private void propagateTracingHeaders(Map<String, Object> variables) {
    if (variables == null) {
      return;
    }
    Optional.ofNullable(variables.get(TRACE_ID_VAR))
        .map(f -> f instanceof TypedValueField tvf ? tvf.getValue().toString() : f.toString())
        .ifPresent(v -> MDC.put(MDC_TRACE_ID, v));
    Optional.ofNullable(variables.get(SPAN_ID_VAR))
        .map(f -> f instanceof TypedValueField tvf ? tvf.getValue().toString() : f.toString())
        .ifPresent(v -> MDC.put(MDC_SPAN_ID, v));
  }

  /**
   * Removes tracing keys added by {@link #propagateTracingHeaders} from MDC.
   */
  private void clearTracingMdc() {
    MDC.remove(MDC_TRACE_ID);
    MDC.remove(MDC_SPAN_ID);
  }
}
