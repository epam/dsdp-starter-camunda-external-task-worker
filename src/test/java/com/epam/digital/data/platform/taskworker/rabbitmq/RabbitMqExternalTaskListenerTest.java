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
import com.rabbitmq.client.Channel;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.camunda.bpm.client.task.impl.ExternalTaskImpl;
import org.camunda.bpm.client.variable.impl.TypedValueField;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RabbitMqExternalTaskListener} covering ACK / NACK scenarios and
 * multi-handler topic dispatch.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RabbitMqExternalTaskListener")
class RabbitMqExternalTaskListenerTest {

  private static final long DELIVERY_TAG = 1L;
  private static final long LOCK_DURATION_MS = 20_000L;
  private static final String TASK_ID = "task-abc";
  private static final String TOPIC_NAME = "my-topic";

  @Mock
  private ExternalTaskHandler handler;
  @Mock
  private ExternalTaskService externalTaskService;
  @Mock
  private JacksonJsonMessageConverter converter;
  @Mock
  private Channel channel;
  @Mock
  private TypedValues typedValues;

  private RabbitMqExternalTaskListener listener;
  private Message rawMessage;

  @BeforeEach
  void setUp() {
    // Single-handler convenience: map the default topic name to the mock handler
    listener = new RabbitMqExternalTaskListener(
        Map.of(TOPIC_NAME, handler),
        externalTaskService, converter, LOCK_DURATION_MS, typedValues);

    lenient().when(typedValues.wrapVariables(any(), anyMap())).thenReturn(new HashMap<>());

    var props = new MessageProperties();
    props.setDeliveryTag(DELIVERY_TAG);
    rawMessage = new Message(new byte[0], props);
  }

  // -------------------------------------------------------------------------
  // Helper: build a valid ExternalTaskMessage
  // -------------------------------------------------------------------------

  private ExternalTaskMessage validMessage() {
    return validMessageForTopic(TOPIC_NAME);
  }

  private ExternalTaskMessage validMessageForTopic(String topicName) {
    return ExternalTaskMessage.builder()
        .taskId(TASK_ID)
        .topicName(topicName)
        .processInstanceId("proc-1")
        .processDefinitionKey("MyProcess")
        .variables(Map.of(
            "X-TRACING-TRACE-ID", "trace-001",
            "X-TRACING-SPAN-ID", "span-002")).build();
  }

  // =========================================================================
  // Scenario 1 — deserialization failure → NACK no-requeue
  // =========================================================================

  @Nested
  @DisplayName("when deserialization fails")
  class DeserializationFailure {

    @Test
    @DisplayName("should NACK without requeue (poison message)")
    void shouldNackWithoutRequeue() throws Exception {
      when(converter.fromMessage(rawMessage))
          .thenThrow(new MessageConversionException("bad payload"));

      listener.onMessage(rawMessage, channel);

      verify(channel).basicNack(DELIVERY_TAG, false, false);
      verify(channel, never()).basicAck(anyLong(), any(Boolean.class));
      verify(externalTaskService, never()).lock(any(String.class), anyLong());
      verify(handler, never()).execute(any(), any());
    }
  }

  // =========================================================================
  // Scenario 2 — unknown topic → NACK no-requeue
  // =========================================================================

  @Nested
  @DisplayName("when no handler is registered for the message topic")
  class UnknownTopic {

    @Test
    @DisplayName("should NACK without requeue")
    void shouldNackWithoutRequeue() throws Exception {
      when(converter.fromMessage(rawMessage)).thenReturn(validMessageForTopic("unknown-topic"));

      listener.onMessage(rawMessage, channel);

      verify(channel).basicNack(DELIVERY_TAG, false, false);
      verify(channel, never()).basicAck(anyLong(), any(Boolean.class));
      verify(externalTaskService, never()).lock(any(String.class), anyLong());
      verify(handler, never()).execute(any(), any());
    }
  }

  // =========================================================================
  // Scenario 3 — lock failure → ACK (task handled by another worker)
  // =========================================================================

  @Nested
  @DisplayName("when Camunda lock fails")
  class LockFailure {

    @Test
    @DisplayName("should ACK and skip handler execution")
    void shouldAckAndSkipHandlerExecution() throws Exception {
      when(converter.fromMessage(rawMessage)).thenReturn(validMessage());
      doThrow(new RuntimeException("already locked"))
          .when(externalTaskService).lock(TASK_ID, LOCK_DURATION_MS);

      listener.onMessage(rawMessage, channel);

      verify(channel).basicAck(DELIVERY_TAG, false);
      verify(channel, never()).basicNack(anyLong(), any(Boolean.class), any(Boolean.class));
      verify(handler, never()).execute(any(), any());
    }
  }

  // =========================================================================
  // Scenario 4 — successful execution → ACK
  // =========================================================================

  @Nested
  @DisplayName("when handler executes successfully")
  class SuccessfulExecution {

    @Test
    @DisplayName("should ACK after handler completes")
    void shouldAckAfterHandlerCompletes() throws Exception {
      when(converter.fromMessage(rawMessage)).thenReturn(validMessage());

      listener.onMessage(rawMessage, channel);

      verify(externalTaskService).lock(TASK_ID, LOCK_DURATION_MS);
      verify(handler).execute(any(ExternalTaskImpl.class), eq(externalTaskService));
      verify(channel).basicAck(DELIVERY_TAG, false);
      verify(channel, never()).basicNack(anyLong(), any(Boolean.class), any(Boolean.class));
    }

    @Test
    @DisplayName("should dispatch to the correct handler for a multi-handler listener")
    void shouldDispatchToCorrectHandlerInMultiHandlerMode() throws Exception {
      var handlerA = mock(ExternalTaskHandler.class);
      var handlerB = mock(ExternalTaskHandler.class);
      var multiListener = new RabbitMqExternalTaskListener(
          Map.of("topic-a", handlerA, "topic-b", handlerB),
          externalTaskService, converter, LOCK_DURATION_MS, typedValues);

      var msgA = validMessageForTopic("topic-a");
      when(converter.fromMessage(rawMessage)).thenReturn(msgA);

      multiListener.onMessage(rawMessage, channel);

      verify(handlerA).execute(any(ExternalTaskImpl.class), eq(externalTaskService));
      verify(handlerB, never()).execute(any(), any());
      verify(channel).basicAck(DELIVERY_TAG, false);
    }

    @Test
    @DisplayName("should pass tracing variables to the synthetic ExternalTask")
    void shouldInjectTracingHeadersAsVariables() throws Exception {
      var validMessage = validMessage();
      when(converter.fromMessage(rawMessage)).thenReturn(validMessage);
      when(typedValues.serializeVariables(validMessage.getVariables())).thenReturn(
          Map.of(
              "X-TRACING-TRACE-ID", new TypedValueField(),
              "X-TRACING-SPAN-ID", new TypedValueField()));

      listener.onMessage(rawMessage, channel);

      // Verify that typedValues.wrapVariables was called with a map containing tracing variable keys
      var varMapCaptor = ArgumentCaptor.forClass(Map.class);
      verify(typedValues).wrapVariables(any(ExternalTaskImpl.class), varMapCaptor.capture());
      var varMap = varMapCaptor.getValue();
      assertThat(varMap)
          .containsKeys("X-TRACING-TRACE-ID", "X-TRACING-SPAN-ID");
    }

    @Test
    @DisplayName("should build the synthetic ExternalTask with all message fields")
    void shouldBuildSyntheticExternalTaskWithAllMessageFields() throws Exception {
      var msg = validMessage();
      when(converter.fromMessage(rawMessage)).thenReturn(msg);

      var taskCaptor = ArgumentCaptor.forClass(ExternalTaskImpl.class);
      listener.onMessage(rawMessage, channel);

      verify(handler).execute(taskCaptor.capture(), any());
      var task = taskCaptor.getValue();
      assertThat(task.getId()).isEqualTo(TASK_ID);
      assertThat(task.getTopicName()).isEqualTo(TOPIC_NAME);
      assertThat(task.getProcessInstanceId()).isEqualTo("proc-1");
      assertThat(task.getProcessDefinitionKey()).isEqualTo("MyProcess");
      assertThat(task.getPriority()).isZero();
    }
  }

  // =========================================================================
  // Scenario 5 — handler throws exception → NACK no-requeue
  // =========================================================================

  @Nested
  @DisplayName("when handler throws an exception")
  class HandlerException {

    @Test
    @DisplayName("should NACK without requeue")
    void shouldNackWithoutRequeue() throws Exception {
      when(converter.fromMessage(rawMessage)).thenReturn(validMessage());
      doThrow(new RuntimeException("handler boom"))
          .when(handler).execute(any(), any());

      listener.onMessage(rawMessage, channel);

      verify(channel).basicNack(DELIVERY_TAG, false, false);
      verify(channel, never()).basicAck(anyLong(), any(Boolean.class));
    }
  }
}
