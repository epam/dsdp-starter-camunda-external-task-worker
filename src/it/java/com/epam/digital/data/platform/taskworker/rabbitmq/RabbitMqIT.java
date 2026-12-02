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
import com.epam.digital.data.platform.storage.context.service.ApplicationContextService;
import com.epam.digital.data.platform.taskworker.ExternalTaskHandlerAutoConfiguration;
import com.epam.digital.data.platform.taskworker.config.TestConfig;
import com.epam.digital.data.platform.taskworker.exception.ExternalTaskException;
import com.epam.digital.data.platform.taskworker.handler.AbstractExternalTaskHandler;
import com.epam.digital.data.platform.taskworker.rabbitmq.config.RabbitMqTestConfig;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.rabbitmq.client.Channel;
import io.micrometer.observation.ObservationRegistry;
import org.awaitility.Awaitility;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

/**
 * Integration test for the RabbitMQ-based external task processing path.
 *
 * <p>The test verifies the full flow:
 * <ol>
 *   <li>Build an AMQP {@link Message} that carries an {@link ExternalTaskMessage} payload.</li>
 *   <li>Pass it directly to {@link RabbitMqExternalTaskListener#onMessage} with a mock channel.</li>
 *   <li>The listener locks the task via the Camunda engine (WireMock stub).</li>
 *   <li>{@code TestTaskHandler} executes and completes the task via the engine (WireMock stub).</li>
 *   <li>Verify the Camunda engine received a {@code POST /external-task/{id}/complete} request.</li>
 * </ol>
 *
 * <p>Two handlers are registered — {@code RabbitMqTestTaskHandler} (topic {@code rabbitmq-test-task})
 * and {@code RabbitMqSecondTaskHandler} (topic {@code rabbitmq-second-task}) — to exercise the
 * multi-topic dispatch capability of the shared listener.
 *
 * <p>No real RabbitMQ broker is required — the {@link RabbitMqTestConfig} provides a mocked
 * {@code ConnectionFactory} so the {@code SimpleMessageListenerContainer} starts without errors.
 * The listener is invoked directly to keep the test fast and deterministic.
 */
@SpringBootTest(classes = {
    ExternalTaskHandlerAutoConfiguration.class,
    TestConfig.class,
    RabbitMqTestConfig.class,
    RabbitMqIT.RabbitMqTestTaskHandler.class,
    RabbitMqIT.RabbitMqSecondTaskHandler.class,
    CacheAutoConfiguration.class,
    JacksonAutoConfiguration.class
})
@ActiveProfiles({"test", "rabbitmq-test"})
@AutoConfigureMetrics
@AutoConfigureTracing
@EnableCaching
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("RabbitMqExternalTaskHandlerIT")
@ImportAutoConfiguration(FeignAutoConfiguration.class)
class RabbitMqIT {

  private static final String TASK_ID = "rabbitmq-task-id";
  private static final String PROCESS_INSTANCE_ID = "rabbitmq-proc-instance";
  private static final String PROCESS_DEFINITION_KEY = "RabbitMqProcess";
  private static final long DELIVERY_TAG = 42L;

  @Autowired
  private RabbitMqExternalTaskListener listener;

  @Autowired
  private JacksonJsonMessageConverter messageConverter;

  @Autowired
  private WireMockServer camundaMockServer;

  @Autowired
  private ObjectMapper objectMapper;

  private Channel mockChannel;

  @BeforeEach
  void setUp() {
    mockChannel = Mockito.mock(Channel.class);
  }

  @AfterEach
  void tearDown() {
    camundaMockServer.resetAll();
  }

  @Test
  @DisplayName("should lock task, execute handler, and complete task via Camunda engine")
  void shouldLockTaskExecuteHandlerAndCompleteTask() throws Exception {
    // Arrange — stub the Camunda engine endpoints
    stubFor(post(urlPathEqualTo("/api/external-task/" + TASK_ID + "/lock"))
        .willReturn(aResponse().withStatus(204)));
    stubFor(post(urlPathEqualTo("/api/external-task/" + TASK_ID + "/complete"))
        .willReturn(aResponse().withStatus(204)));

    var amqpMessage = buildAmqpMessage(buildExternalTaskMessage("rabbitmq-test-task"));

    // Act — deliver the message directly to the listener
    listener.onMessage(amqpMessage, mockChannel);

    // Assert — Camunda engine received a /complete call
    Awaitility.await().atMost(2, TimeUnit.SECONDS).untilAsserted(() ->
        camundaMockServer.verify(1,
            postRequestedFor(urlPathEqualTo("/api/external-task/" + TASK_ID + "/complete"))));

    // The mock channel should have been ACK'd
    Mockito.verify(mockChannel).basicAck(DELIVERY_TAG, false);
  }

  @Test
  @DisplayName("should dispatch to the second handler when topic is 'rabbitmq-second-task'")
  void shouldDispatchToSecondHandlerForSecondTopic() throws Exception {
    // Arrange — stub the Camunda engine endpoints for the second task
    stubFor(post(urlPathEqualTo("/api/external-task/" + TASK_ID + "/lock"))
        .willReturn(aResponse().withStatus(204)));
    stubFor(post(urlPathEqualTo("/api/external-task/" + TASK_ID + "/complete"))
        .willReturn(aResponse().withStatus(204)));

    var amqpMessage = buildAmqpMessage(buildExternalTaskMessage("rabbitmq-second-task"));

    // Act
    listener.onMessage(amqpMessage, mockChannel);

    // Assert — engine received /complete (second handler also completes the task)
    Awaitility.await().atMost(2, TimeUnit.SECONDS).untilAsserted(() ->
        camundaMockServer.verify(1,
            postRequestedFor(urlPathEqualTo("/api/external-task/" + TASK_ID + "/complete"))));
    Mockito.verify(mockChannel).basicAck(DELIVERY_TAG, false);
  }

  @Test
  @DisplayName("should ACK message when task lock fails (task already handled)")
  void shouldAckWhenLockFails() throws Exception {
    // Arrange — engine returns 500 on lock (task already completed by another worker)
    stubFor(post(urlPathEqualTo("/api/external-task/" + TASK_ID + "/lock"))
        .willReturn(aResponse().withStatus(500).withBody("already locked")));

    var amqpMessage = buildAmqpMessage(buildExternalTaskMessage("rabbitmq-test-task"));

    // Act
    listener.onMessage(amqpMessage, mockChannel);

    // Assert — ACK'd, no complete call made
    Mockito.verify(mockChannel).basicAck(DELIVERY_TAG, false);
    camundaMockServer.verify(0,
        postRequestedFor(urlPathEqualTo("/api/external-task/" + TASK_ID + "/complete")));
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  private ExternalTaskMessage buildExternalTaskMessage(String topicName) {
    return ExternalTaskMessage.builder()
        .taskId(TASK_ID)
        .topicName(topicName)
        .processInstanceId(PROCESS_INSTANCE_ID)
        .processDefinitionKey(PROCESS_DEFINITION_KEY)
        .variables(Map.of(
            "X-TRACING-TRACE-ID", "it-trace-001",
            "X-TRACING-SPAN-ID", "it-span-002",
            "requiredVar", "it-value"))
        .build();
  }

  private Message buildAmqpMessage(ExternalTaskMessage externalTaskMessage) throws Exception {
    var json = objectMapper.writeValueAsBytes(externalTaskMessage);
    var props = new MessageProperties();
    props.setDeliveryTag(DELIVERY_TAG);
    props.setContentType("application/json");
    props.setHeader("__TypeId__", ExternalTaskMessage.class.getName());
    return new Message(json, props);
  }

  // -------------------------------------------------------------------------
  // Test task handler
  // -------------------------------------------------------------------------

  /**
   * Minimal handler implementation used only within this IT.
   * It subscribes to the {@code rabbitmq-test-task} topic and returns the required variable
   * so the listener can complete the task.
   */
  @Component
  @Primary
  @ExternalTaskSubscription("rabbitmq-test-task")
  static class RabbitMqTestTaskHandler extends AbstractExternalTaskHandler {

    public RabbitMqTestTaskHandler(
        ApplicationContextService applicationContextService,
        ObservationRegistry observationRegistry) {
      super(applicationContextService, observationRegistry);
    }

    @Override
    protected Map<String, Object> executeExternalTask(
        @NonNull ExternalTask externalTask,
        @NonNull ExternalTaskService externalTaskService)
        throws ExternalTaskException {
      String val = resolveRequiredVariable(externalTask, "requiredVar");
      return Map.of("result", val + "-processed");
    }
  }

  /**
   * Second handler subscribed to {@code rabbitmq-second-task} — used to verify multi-topic
   * dispatch within a single {@link RabbitMqExternalTaskListener} instance.
   */
  @Component
  @ExternalTaskSubscription("rabbitmq-second-task")
  static class RabbitMqSecondTaskHandler extends AbstractExternalTaskHandler {

    public RabbitMqSecondTaskHandler(
        ApplicationContextService applicationContextService,
        ObservationRegistry observationRegistry) {
      super(applicationContextService, observationRegistry);
    }

    @Override
    protected Map<String, Object> executeExternalTask(
        @NonNull ExternalTask externalTask,
        @NonNull ExternalTaskService externalTaskService)
        throws ExternalTaskException {
      String val = resolveRequiredVariable(externalTask, "requiredVar");
      return Map.of("secondResult", val + "-second-processed");
    }
  }
}
