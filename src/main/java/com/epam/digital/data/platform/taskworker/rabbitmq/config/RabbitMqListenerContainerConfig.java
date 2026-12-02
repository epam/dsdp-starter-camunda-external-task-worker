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

import com.epam.digital.data.platform.bpms.api.dto.ExternalTaskMessage;
import com.epam.digital.data.platform.taskworker.rabbitmq.RabbitMqExternalTaskListener;
import com.epam.digital.data.platform.taskworker.rabbitmq.config.RabbitMqConsumerProperties.TopicConfig;
import com.epam.digital.data.platform.taskworker.tracing.client.TracingExternalTaskClientBuilder;
import com.epam.digital.data.platform.taskworker.tracing.client.TracingExternalTaskService;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import org.aopalliance.intercept.MethodInterceptor;
import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTaskHandler;
import org.camunda.bpm.client.variable.impl.TypedValues;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.DefaultClassMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Spring configuration that wires up the RabbitMQ listener infrastructure for
 * event-driven external task processing.
 *
 * <p>All beans declared here are gated on
 * {@code external-task.rabbitmq.enabled=true}, so they have zero impact on
 * deployments that do not opt in to the RabbitMQ consumer mode.
 *
 * <p>For each entry in {@link RabbitMqConsumerProperties#getTopics()} the configuration
 * declares a durable {@link Queue} and a {@link Binding} to the topic's exchange. All
 * queues are consumed by a <em>single</em> {@link SimpleMessageListenerContainer} whose
 * concurrency and retry settings come from the top-level
 * {@link RabbitMqConsumerProperties} fields (not per-topic).
 *
 * <p>The configuration creates:
 * <ul>
 *   <li>One durable {@link Queue} per configured topic, with an optional dead-letter
 *       exchange header when {@code dead-letter-exchange} is set for that topic.</li>
 *   <li>One durable {@link TopicExchange} per unique exchange name across all topics.</li>
 *   <li>One {@link Binding} per topic that ties its queue to the exchange using the
 *       configured {@code routing-key}.</li>
 *   <li>A {@link RabbitAdmin} that applies all topology declarations to the broker on startup.</li>
 *   <li>A {@link JacksonJsonMessageConverter} pre-configured to deserialize
 *       {@link ExternalTaskMessage} objects.</li>
 *   <li>A {@link TracingExternalTaskService} that reuses the existing
 *       {@link org.camunda.bpm.client.impl.EngineClient} (shared with the standard Camunda
 *       client) to lock, complete, and report failures with full OTel tracing.</li>
 *   <li>A single {@link RabbitMqExternalTaskListener} holding all topic-to-handler mappings.</li>
 *   <li>One {@link SimpleMessageListenerContainer} with MANUAL acknowledgement mode listening
 *       to all topic queues, with concurrency and retry governed by top-level properties.</li>
 * </ul>
 *
 * @see RabbitMqConsumerProperties
 * @see RabbitMqExternalTaskListener
 */
@Configuration
@ConditionalOnProperty(prefix = "external-task.rabbitmq", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class RabbitMqListenerContainerConfig {

  private final RabbitMqConsumerProperties properties;
  private final ConnectionFactory connectionFactory;

  /**
   * Declares all durable queues — one per configured topic.
   *
   * <p>When a topic's {@link TopicConfig#getDeadLetterExchange()} is set, the corresponding
   * queue is created with an {@code x-dead-letter-exchange} argument so that NACK'd
   * (no-requeue) messages are automatically routed to the dead-letter exchange.
   *
   * @return list of durable queues, one per topic configuration entry
   */
  @Bean
  public List<Queue> externalTaskQueues() {
    return properties.getTopics().stream()
        .map(topic -> {
          var builder = QueueBuilder.durable(topic.getQueueName());
          if (topic.getDeadLetterExchange() != null) {
            builder.deadLetterExchange(topic.getDeadLetterExchange());
          }
          return builder.build();
        })
        .toList();
  }

  /**
   * Declares one durable {@link TopicExchange} per unique exchange name across all topic
   * configurations. Multiple topics may share the same exchange.
   *
   * @return list of distinct durable topic exchanges
   */
  @Bean
  public List<TopicExchange> externalTaskExchanges() {
    return properties.getTopics().stream()
        .map(TopicConfig::getExchangeName)
        .distinct()
        .map(name -> new TopicExchange(name, true, false))
        .toList();
  }

  /**
   * Creates one {@link Binding} per topic, tying each topic's queue to its exchange using the
   * configured routing key.
   *
   * @return list of bindings, one per topic configuration entry
   */
  @Bean
  public List<Binding> externalTaskBindings() {
    return properties.getTopics().stream()
        .map(topic -> {
          var queue = new Queue(topic.getQueueName());
          var exchange = new TopicExchange(topic.getExchangeName());
          return BindingBuilder.bind(queue).to(exchange).with(topic.getRoutingKey());
        })
        .toList();
  }

  /**
   * Creates a {@link RabbitAdmin} preloaded with all queue, exchange, and binding declarations
   * so that they are applied to the broker on the first connection.
   *
   * <p>{@link RabbitAdmin} only auto-declares {@link org.springframework.amqp.core.Declarable}
   * beans that are registered <em>individually</em> in the Spring context. Beans wrapped in a
   * {@code List<>} are invisible to its bean-scanning logic. To work around this, the queues,
   * exchanges, and bindings are passed directly to
   * {@link RabbitAdmin#declareQueue(Queue)},
   * {@link RabbitAdmin#declareExchange(org.springframework.amqp.core.Exchange)}, and
   * {@link RabbitAdmin#declareBinding(Binding)} so that the topology is always declared
   * regardless of how Spring registers the list beans.
   *
   * @return a {@link RabbitAdmin} that will declare all external-task topology on startup
   */
  @Bean
  public RabbitAdmin externalTaskRabbitAdmin() {
    var admin = new RabbitAdmin(connectionFactory);
    externalTaskQueues().forEach(admin::declareQueue);
    externalTaskExchanges().forEach(admin::declareExchange);
    externalTaskBindings().forEach(admin::declareBinding);
    return admin;
  }

  /**
   * Jackson message converter configured to deserialize AMQP message bodies into
   * {@link ExternalTaskMessage} instances.
   *
   * @param jsonMapper the application-wide {@link JsonMapper} registered by
   *                   {@code JacksonAutoConfiguration}
   * @return a configured {@link JacksonJsonMessageConverter}
   */
  @Bean
  public JacksonJsonMessageConverter rabbitWorkerMessageConverter(JsonMapper jsonMapper) {
    var classMapper = new DefaultClassMapper();
    classMapper.setDefaultType(ExternalTaskMessage.class);
    classMapper.setTrustedPackages(ExternalTaskMessage.class.getPackageName());

    var converter = new JacksonJsonMessageConverter(jsonMapper);
    converter.setClassMapper(classMapper);
    return converter;
  }

  /**
   * Creates a {@link TracingExternalTaskService} dedicated to the RabbitMQ consumer path.
   *
   * <p>The service is backed by the same {@link org.camunda.bpm.client.impl.EngineClient}
   * that the main Camunda polling client uses, so lock, complete, and failure calls go to
   * the engine through the same traced HTTP channel (including Keycloak auth interceptors
   * when configured).
   *
   * <p>The {@link ExternalTaskClient} parameter is declared solely to enforce bean creation
   * ordering: the client must be built first so that
   * {@link TracingExternalTaskClientBuilder#getEngineClient()} returns a non-null value.
   *
   * @param builder             the tracing client builder that holds the engine client after
   *                            the Camunda client has been built
   * @param observationRegistry Micrometer observation registry for OTel tracing
   * @param client              the Camunda external task client (used only to enforce init order)
   * @return a tracing-capable {@link TracingExternalTaskService}
   */
  @Bean
  public TracingExternalTaskService rabbitMqExternalTaskService(
      TracingExternalTaskClientBuilder builder,
      ObservationRegistry observationRegistry,
      ExternalTaskClient client) {
    return new TracingExternalTaskService(builder.getEngineClient(), observationRegistry);
  }

  /**
   * Creates the {@link RabbitMqExternalTaskListener} that dispatches AMQP messages to the
   * correct {@link ExternalTaskHandler} based on the task's topic name.
   *
   * <p>Spring injects all {@link ExternalTaskHandler} beans in the context as a
   * {@code Map<String, ExternalTaskHandler>} keyed by bean name. Each handler is then
   * inspected for an {@link ExternalTaskSubscription} annotation; those whose topic value
   * matches one of the configured topic names are included in the dispatch map passed to
   * the listener.
   *
   * @param allHandlers         all {@link ExternalTaskHandler} beans, keyed by bean name
   * @param externalTaskService the tracing-capable service for Camunda engine interaction
   * @param converter           the Jackson message converter
   * @param lockDurationMs      lock duration read from
   *                            {@code camunda.bpm.client.lock-duration} (default 20 000 ms)
   * @param builder             the tracing client builder used to obtain the {@link TypedValues}
   *                            instance for wrapping task variables on synthetic tasks
   * @return a configured listener ready to be registered with the container
   */
  @Bean
  public RabbitMqExternalTaskListener rabbitMqExternalTaskListener(
      Map<String, ExternalTaskHandler> allHandlers,
      TracingExternalTaskService externalTaskService,
      JacksonJsonMessageConverter converter,
      @Value("${camunda.bpm.client.lock-duration:20000}") long lockDurationMs,
      TracingExternalTaskClientBuilder builder) {
    var handlersByTopic = resolveHandlersByTopic(allHandlers);
    return new RabbitMqExternalTaskListener(
        handlersByTopic, externalTaskService, converter, lockDurationMs, builder.getTypedValues());
  }

  /**
   * Creates the AMQP {@link SimpleMessageListenerContainer} with MANUAL acknowledgement mode.
   *
   * <p>The container listens to <em>all</em> topic queues declared in
   * {@link RabbitMqConsumerProperties#getTopics()}. Concurrency, prefetch, and consumer
   * scaling settings are taken from the top-level {@link RabbitMqConsumerProperties} fields
   * and apply uniformly to the shared container.
   *
   * <p>Scale-up speed is controlled by two properties:
   * <ul>
   *   <li>{@link RabbitMqConsumerProperties#getStartConsumerMinIntervalMs()} — minimum time
   *       between spawning two consecutive new consumer threads. Lowering this allows a faster
   *       ramp-up under sudden load spikes.</li>
   *   <li>{@link RabbitMqConsumerProperties#getConsecutiveActiveTrigger()} — number of
   *       consecutive monitor cycles an existing consumer must be active before a new one is
   *       started. Setting to {@code 1} triggers scale-up on the first observed active cycle.</li>
   * </ul>
   *
   * <p>Scale-down speed is controlled by two properties:
   * <ul>
   *   <li>{@link RabbitMqConsumerProperties#getStopConsumerMinIntervalMs()} — minimum time
   *       between stopping two consecutive idle consumer threads. Lowering this allows faster
   *       shrinking-back toward {@code concurrentConsumers} after a load subsides.</li>
   *   <li>{@link RabbitMqConsumerProperties#getConsecutiveIdleTrigger()} — number of
   *       consecutive idle receive cycles a consumer must observe before nominating itself
   *       for removal. Lower values cause consumers to self-remove sooner.</li>
   * </ul>
   *
   * When {@link RabbitMqConsumerProperties#getRetryMaxAttempts()} is greater than zero, a
   * Spring Retry interceptor with exponential back-off is added; exhausted retries route the
   * message to the dead-letter exchange via {@link RejectAndDontRequeueRecoverer}.
   *
   * @param listener the shared message listener to register with the container
   * @return a fully configured {@link SimpleMessageListenerContainer}
   */
  @Bean
  public SimpleMessageListenerContainer externalTaskListenerContainer(
      RabbitMqExternalTaskListener listener) {
    var queueNames = properties.getTopics().stream()
        .map(TopicConfig::getQueueName)
        .toArray(String[]::new);

    var container = new SimpleMessageListenerContainer(connectionFactory);
    container.setQueueNames(queueNames);
    container.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    container.setMessageListener(listener);
    container.setConcurrentConsumers(properties.getConcurrentConsumers());
    container.setMaxConcurrentConsumers(properties.getMaxConcurrentConsumers());
    container.setPrefetchCount(properties.getPrefetchCount());
    container.setStartConsumerMinInterval(properties.getStartConsumerMinIntervalMs());
    container.setConsecutiveActiveTrigger(properties.getConsecutiveActiveTrigger());
    container.setStopConsumerMinInterval(properties.getStopConsumerMinIntervalMs());
    container.setConsecutiveIdleTrigger(properties.getConsecutiveIdleTrigger());

    if (properties.getRetryMaxAttempts() > 0) {
      container.setAdviceChain(buildRetryInterceptor());
    }
    return container;
  }

  /**
   * Builds a topic-to-handler map from all {@link ExternalTaskHandler} beans in the context.
   *
   * <p>The topic name is resolved by inspecting the
   * {@link ExternalTaskSubscription} annotation on the handler's class (or its superclasses /
   * implemented interfaces). If a handler carries an {@code @ExternalTaskSubscription} whose
   * value matches one of the configured topic names it is included in the result map.
   *
   * @param allHandlers all {@link ExternalTaskHandler} beans in the application context,
   *                    keyed by Spring bean name
   * @return map of topic name → handler containing only entries relevant to the configured topics
   */
  private Map<String, ExternalTaskHandler> resolveHandlersByTopic(
      Map<String, ExternalTaskHandler> allHandlers) {
    var configuredTopics = properties.getTopics().stream()
        .map(TopicConfig::getTopicName)
        .collect(Collectors.toSet());

    Map<String, ExternalTaskHandler> result = new LinkedHashMap<>();
    for (var handler : allHandlers.values()) {
      var annotation = findExternalTaskSubscription(handler.getClass());
      if (annotation != null && configuredTopics.contains(annotation.value())) {
        result.put(annotation.value(), handler);
      }
    }
    return result;
  }

  /**
   * Searches for an {@link ExternalTaskSubscription} annotation on the given class and its
   * superclasses, stopping at {@link Object}.
   *
   * @param cls the class to inspect
   * @return the annotation instance, or {@code null} if not found
   */
  private ExternalTaskSubscription findExternalTaskSubscription(Class<?> cls) {
    while (cls != null && cls != Object.class) {
      var annotation = cls.getAnnotation(ExternalTaskSubscription.class);
      if (annotation != null) {
        return annotation;
      }
      cls = cls.getSuperclass();
    }
    return null;
  }

  /**
   * Builds a stateless Spring Retry interceptor with exponential back-off using top-level
   * retry properties.
   *
   * @return a configured {@link MethodInterceptor}
   */
  private MethodInterceptor buildRetryInterceptor() {
    return RetryInterceptorBuilder.stateless()
        .maxRetries(properties.getRetryMaxAttempts())
        .backOffOptions(
            properties.getRetryInitialIntervalMs(),
            properties.getRetryMultiplier(),
            properties.getRetryMaxIntervalMs())
        .recoverer(new RejectAndDontRequeueRecoverer())
        .build();
  }
}
