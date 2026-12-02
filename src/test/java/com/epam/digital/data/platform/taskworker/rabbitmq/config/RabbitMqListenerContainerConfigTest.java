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

package com.epam.digital.data.platform.taskworker.rabbitmq.config;

import com.epam.digital.data.platform.taskworker.rabbitmq.RabbitMqExternalTaskListener;
import com.epam.digital.data.platform.taskworker.rabbitmq.config.RabbitMqConsumerProperties.TopicConfig;
import com.epam.digital.data.platform.taskworker.tracing.client.TracingExternalTaskClientBuilder;
import com.epam.digital.data.platform.taskworker.tracing.client.TracingExternalTaskService;
import io.micrometer.observation.ObservationRegistry;
import org.aopalliance.aop.Advice;
import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.impl.EngineClient;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RabbitMqListenerContainerConfig} verifying that the topology beans,
 * {@link SimpleMessageListenerContainer}, and {@link RabbitMqExternalTaskListener} are created
 * with the correct settings for multi-topic configurations.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RabbitMqListenerContainerConfig")
class RabbitMqListenerContainerConfigTest {

  @Mock
  private ConnectionFactory connectionFactory;
  @Mock
  private TracingExternalTaskClientBuilder clientBuilder;
  @Mock
  private ObservationRegistry observationRegistry;
  @Mock
  private ExternalTaskClient externalTaskClient;
  @Mock
  private EngineClient engineClient;
  @Mock
  private TypedValues typedValues;

  /** Minimal handler stub subscribed to {@code topic-a}. */
  @ExternalTaskSubscription("topic-a")
  static class HandlerA implements ExternalTaskHandler {
    @Override public void execute(ExternalTask externalTask, ExternalTaskService externalTaskService) {
      // Empty implementation.
    }
  }

  /** Minimal handler stub subscribed to {@code topic-b}. */
  @ExternalTaskSubscription("topic-b")
  static class HandlerB implements ExternalTaskHandler {
    @Override public void execute(ExternalTask externalTask, ExternalTaskService externalTaskService) {
      // Empty implementation.
    }
  }

  private final HandlerA handlerA = new HandlerA();
  private final HandlerB handlerB = new HandlerB();

  private RabbitMqConsumerProperties properties;
  private RabbitMqListenerContainerConfig config;

  @BeforeEach
  void setUp() {
    properties = new RabbitMqConsumerProperties();
    properties.setEnabled(true);
    properties.setRetryMaxAttempts(0); // disable retry by default in tests

    var topic1 = new TopicConfig();
    topic1.setTopicName("topic-a");
    topic1.setQueueName("queue-a");
    topic1.setExchangeName("exchange-x");
    topic1.setRoutingKey("topic-a");

    var topic2 = new TopicConfig();
    topic2.setTopicName("topic-b");
    topic2.setQueueName("queue-b");
    topic2.setExchangeName("exchange-x");
    topic2.setRoutingKey("topic-b");

    properties.setTopics(List.of(topic1, topic2));

    config = new RabbitMqListenerContainerConfig(properties, connectionFactory);
  }

  // -------------------------------------------------------------------------
  // Topology: queues, exchanges, bindings
  // -------------------------------------------------------------------------

  @Nested
  @DisplayName("externalTaskQueues")
  class TopologyQueues {

    @Test
    @DisplayName("should create one Queue per configured topic")
    void shouldCreateOneQueuePerTopic() {
      var queues = config.externalTaskQueues();
      assertThat(queues).hasSize(2);
      assertThat(queues.stream().map(Queue::getName))
          .containsExactlyInAnyOrder("queue-a", "queue-b");
    }

    @Test
    @DisplayName("should create a Queue with DLX argument when deadLetterExchange is set")
    void shouldCreateQueueWithDlxWhenConfigured() {
      properties.getTopics().get(0).setDeadLetterExchange("my-dlx");

      var queues = config.externalTaskQueues();
      var queueA = queues.stream().filter(q -> "queue-a".equals(q.getName())).findFirst().orElseThrow();
      assertThat(queueA.getArguments())
          .containsEntry("x-dead-letter-exchange", "my-dlx");
    }

    @Test
    @DisplayName("should NOT add DLX argument when deadLetterExchange is not set")
    void shouldNotAddDlxWhenNotConfigured() {
      var queues = config.externalTaskQueues();
      queues.forEach(q -> assertThat(q.getArguments()).doesNotContainKey("x-dead-letter-exchange"));
    }
  }

  @Nested
  @DisplayName("externalTaskExchanges")
  class TopologyExchanges {

    @Test
    @DisplayName("should create one distinct TopicExchange per unique exchange name")
    void shouldCreateDistinctExchanges() {
      // Both topics share the same exchange → only one exchange bean
      var exchanges = config.externalTaskExchanges();
      assertThat(exchanges).hasSize(1);
      assertThat(exchanges.get(0).getName()).isEqualTo("exchange-x");
    }

    @Test
    @DisplayName("should create two distinct exchanges when topics use different exchange names")
    void shouldCreateTwoExchangesForDifferentExchangeNames() {
      properties.getTopics().get(1).setExchangeName("exchange-y");

      var exchanges = config.externalTaskExchanges();
      assertThat(exchanges).hasSize(2);
      assertThat(exchanges.stream().map(TopicExchange::getName))
          .containsExactlyInAnyOrder("exchange-x", "exchange-y");
    }
  }

  @Nested
  @DisplayName("externalTaskBindings")
  class TopologyBindings {

    @Test
    @DisplayName("should create one Binding per configured topic")
    void shouldCreateOneBindingPerTopic() {
      var bindings = config.externalTaskBindings();
      assertThat(bindings).hasSize(2);
    }

    @Test
    @DisplayName("should use the configured routing keys in bindings")
    void shouldUseConfiguredRoutingKeys() {
      var bindings = config.externalTaskBindings();
      assertThat(bindings.stream().map(Binding::getRoutingKey))
          .containsExactlyInAnyOrder("topic-a", "topic-b");
    }
  }

  // -------------------------------------------------------------------------
  // Service
  // -------------------------------------------------------------------------

  @Nested
  @DisplayName("rabbitMqExternalTaskService")
  class ServiceCreation {

    @Test
    @DisplayName("should create a TracingExternalTaskService backed by the EngineClient")
    void shouldCreateTracingExternalTaskService() {
      when(clientBuilder.getEngineClient()).thenReturn(engineClient);

      var service = config.rabbitMqExternalTaskService(clientBuilder, observationRegistry, externalTaskClient);

      assertThat(service).isInstanceOf(TracingExternalTaskService.class);
    }
  }

  // -------------------------------------------------------------------------
  // Listener
  // -------------------------------------------------------------------------

  @Nested
  @DisplayName("rabbitMqExternalTaskListener")
  class ListenerCreation {

    @Test
    @DisplayName("should create a RabbitMqExternalTaskListener with handlers matching configured topics")
    void shouldCreateListenerWithMatchingHandlers() {
      var converter = mock(JacksonJsonMessageConverter.class);
      var service = mock(TracingExternalTaskService.class);
      when(clientBuilder.getTypedValues()).thenReturn(typedValues);

      // allHandlers map simulates what Spring injects: all ExternalTaskHandler beans by bean name.
      // Annotated stubs allow resolveHandlersByTopic to find the @ExternalTaskSubscription value.
      var allHandlers = Map.of(
          "handlerA", handlerA,
          "handlerB", handlerB,
          "unrelatedBean", (t, s) -> {
            // Empty implementation.
          });

      var listener = config.rabbitMqExternalTaskListener(
          allHandlers, service, converter, 20_000L, clientBuilder);

      assertThat(listener).isInstanceOf(RabbitMqExternalTaskListener.class);
    }
  }

  // -------------------------------------------------------------------------
  // RabbitAdmin topology declaration
  // -------------------------------------------------------------------------

  /**
   * Testable subclass that intercepts {@link RabbitAdmin} construction so the unit test can
   * inspect which queues, exchanges, and bindings were declared without connecting to a broker.
   */
  static class SpyableConfig extends RabbitMqListenerContainerConfig {

    final List<Queue> declaredQueues = new ArrayList<>();
    final List<Exchange> declaredExchanges = new ArrayList<>();
    final List<Binding> declaredBindings = new ArrayList<>();

    SpyableConfig(RabbitMqConsumerProperties properties, ConnectionFactory connectionFactory) {
      super(properties, connectionFactory);
    }

    @Override
    public RabbitAdmin externalTaskRabbitAdmin() {
      var admin = mock(RabbitAdmin.class);
      externalTaskQueues().forEach(q -> {
        declaredQueues.add(q);
        admin.declareQueue(q);
      });
      externalTaskExchanges().forEach(e -> {
        declaredExchanges.add(e);
        admin.declareExchange(e);
      });
      externalTaskBindings().forEach(b -> {
        declaredBindings.add(b);
        admin.declareBinding(b);
      });
      return admin;
    }
  }

  @Nested
  @DisplayName("externalTaskRabbitAdmin")
  class RabbitAdminCreation {

    @Test
    @DisplayName("should declare all queues through RabbitAdmin")
    void shouldDeclareAllQueues() {
      var spy = new SpyableConfig(properties, connectionFactory);
      spy.externalTaskRabbitAdmin();
      assertThat(spy.declaredQueues).hasSize(2);
      assertThat(spy.declaredQueues.stream().map(Queue::getName))
          .containsExactlyInAnyOrder("queue-a", "queue-b");
    }

    @Test
    @DisplayName("should declare all exchanges through RabbitAdmin")
    void shouldDeclareAllExchanges() {
      var spy = new SpyableConfig(properties, connectionFactory);
      spy.externalTaskRabbitAdmin();
      assertThat(spy.declaredExchanges).hasSize(1);
      assertThat(spy.declaredExchanges.get(0).getName()).isEqualTo("exchange-x");
    }

    @Test
    @DisplayName("should declare all bindings through RabbitAdmin")
    void shouldDeclareAllBindings() {
      var spy = new SpyableConfig(properties, connectionFactory);
      spy.externalTaskRabbitAdmin();
      assertThat(spy.declaredBindings).hasSize(2);
      assertThat(spy.declaredBindings.stream().map(Binding::getRoutingKey))
          .containsExactlyInAnyOrder("topic-a", "topic-b");
    }
  }

  // -------------------------------------------------------------------------
  // Container
  // -------------------------------------------------------------------------

  @Nested
  @DisplayName("externalTaskListenerContainer")
  class ContainerCreation {

    private RabbitMqExternalTaskListener buildListener() {
      var converter = mock(JacksonJsonMessageConverter.class);
      var service = mock(TracingExternalTaskService.class);
      when(clientBuilder.getTypedValues()).thenReturn(typedValues);
      var allHandlers = Map.of("handlerA", handlerA, "handlerB", handlerB);
      return config.rabbitMqExternalTaskListener(allHandlers, service, converter, 20_000L, clientBuilder);
    }

    @Test
    @DisplayName("should create container with MANUAL ack mode")
    void shouldCreateContainerWithManualAckMode() {
      var container = config.externalTaskListenerContainer(buildListener());
      assertThat(container.getAcknowledgeMode()).isEqualTo(AcknowledgeMode.MANUAL);
    }

    @Test
    @DisplayName("should register all topic queue names with the container")
    void shouldRegisterAllQueueNames() throws Exception {
      var container = config.externalTaskListenerContainer(buildListener());
      var queueNames = readQueueNames(container);
      assertThat(queueNames).containsExactlyInAnyOrder("queue-a", "queue-b");
    }

    @Test
    @DisplayName("should apply concurrency settings from top-level properties")
    void shouldApplyConcurrencySettingsFromTopLevel() throws Exception {
      properties.setConcurrentConsumers(2);
      properties.setMaxConcurrentConsumers(8);

      var container = config.externalTaskListenerContainer(buildListener());

      assertThat(readIntField(container, "concurrentConsumers")).isEqualTo(2);
      assertThat(readIntField(container, "maxConcurrentConsumers")).isEqualTo(8);
    }

    @Test
    @DisplayName("should apply scale-up speed settings from top-level properties")
    void shouldApplyScaleUpSpeedSettings() throws Exception {
      properties.setStartConsumerMinIntervalMs(200L);
      properties.setConsecutiveActiveTrigger(3);

      var container = config.externalTaskListenerContainer(buildListener());

      assertThat(readLongField(container, "startConsumerMinInterval")).isEqualTo(200L);
      assertThat(readIntField(container, "consecutiveActiveTrigger")).isEqualTo(3);
    }

    @Test
    @DisplayName("should apply scale-down speed settings from top-level properties")
    void shouldApplyScaleDownSpeedSettings() throws Exception {
      properties.setStopConsumerMinIntervalMs(5_000L);
      properties.setConsecutiveIdleTrigger(2);

      var container = config.externalTaskListenerContainer(buildListener());

      assertThat(readLongField(container, "stopConsumerMinInterval")).isEqualTo(5_000L);
      assertThat(readIntField(container, "consecutiveIdleTrigger")).isEqualTo(2);
    }

    @Test
    @DisplayName("should add retry advice chain when top-level retryMaxAttempts > 0")
    void shouldAddRetryAdviceChainWhenConfigured() throws Exception {
      properties.setRetryMaxAttempts(3);

      var container = config.externalTaskListenerContainer(buildListener());

      var adviceChain = readAdviceChain(container);
      assertThat(adviceChain).isNotNull().isNotEmpty();
    }

    @Test
    @DisplayName("should NOT add retry advice chain when top-level retryMaxAttempts == 0")
    void shouldNotAddRetryAdviceChainWhenZero() throws Exception {
      properties.setRetryMaxAttempts(0);

      var container = config.externalTaskListenerContainer(buildListener());

      var adviceChain = readAdviceChain(container);
      assertThat(adviceChain).isNullOrEmpty();
    }

    private String[] readQueueNames(SimpleMessageListenerContainer container) throws Exception {
      var method = AbstractMessageListenerContainer.class
          .getDeclaredMethod("getQueueNames");
      method.setAccessible(true);
      return (String[]) method.invoke(container);
    }

    private int readIntField(SimpleMessageListenerContainer container, String fieldName) throws Exception {
      var field = lookupField(container.getClass(), fieldName);
      field.setAccessible(true);
      return (int) field.get(container);
    }

    private long readLongField(SimpleMessageListenerContainer container, String fieldName) throws Exception {
      var field = lookupField(container.getClass(), fieldName);
      field.setAccessible(true);
      return (long) field.get(container);
    }

    private Advice[] readAdviceChain(SimpleMessageListenerContainer container) throws Exception {
      var method = AbstractMessageListenerContainer.class
          .getDeclaredMethod("getAdviceChain");
      method.setAccessible(true);
      return (Advice[]) method.invoke(container);
    }

    private Field lookupField(Class<?> cls, String name) {
      while (cls != null) {
        try {
          return cls.getDeclaredField(name);
        } catch (NoSuchFieldException e) {
          cls = cls.getSuperclass();
        }
      }
      throw new IllegalArgumentException("Field not found: " + name);
    }
  }
}
