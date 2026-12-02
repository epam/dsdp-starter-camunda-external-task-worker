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

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties for the RabbitMQ-based external task consumer.
 *
 * <p>Bound to the {@code external-task.rabbitmq} prefix. The {@code topics} list allows
 * a single worker application to consume from <em>multiple</em> Camunda topics, each backed
 * by its own queue and exchange binding. Concurrency and retry settings apply globally to the
 * shared {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer}.
 *
 * <p>Example {@code application.yml} snippet for a worker that handles two topics:
 * <pre>{@code
 * external-task:
 *   rabbitmq:
 *     enabled: true
 *     concurrent-consumers: 2
 *     max-concurrent-consumers: 10
 *     prefetch-count: 1
 *     start-consumer-min-interval-ms: 10000
 *     consecutive-active-trigger: 10
 *     retry-max-attempts: 3
 *     topics:
 *       - topic-name: sign-task
 *         queue-name: bpm.external-tasks.sign-task
 *         exchange-name: bpm.external-tasks
 *         routing-key: sign-task
 *       - topic-name: send-email-task
 *         queue-name: bpm.external-tasks.send-email-task
 *         exchange-name: bpm.external-tasks
 *         routing-key: send-email-task
 *         dead-letter-exchange: bpm.external-tasks.dlx
 * }</pre>
 *
 * <p>When {@code enabled=false} (the default) no AMQP infrastructure beans are created and
 * the {@code topics} list is ignored, so existing deployments are unaffected.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "external-task.rabbitmq")
public class RabbitMqConsumerProperties {

  /**
   * Whether the RabbitMQ-based external task consumer is active.
   * Defaults to {@code false} — no AMQP connection is created unless explicitly enabled.
   */
  private boolean enabled = false;

  /**
   * Minimum number of concurrent AMQP consumer threads across all topic queues.
   */
  private int concurrentConsumers = 1;

  /**
   * Maximum number of concurrent AMQP consumer threads the container may scale up to.
   */
  private int maxConcurrentConsumers = 5;

  /**
   * Number of messages a single consumer thread fetches from the broker before acknowledging.
   * Keep at {@code 1} for fair dispatching across all topic queues.
   */
  private int prefetchCount = 1;

  /**
   * Minimum time in milliseconds between spawning two consecutive new consumer threads.
   *
   * <p>Maps to {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer#setStartConsumerMinInterval}.
   * Lower values allow the container to ramp up consumer count faster when messages are
   * arriving faster than existing consumers can process them. Defaults to {@code 10 000 ms}
   * (Spring's own default).
   */
  private long startConsumerMinIntervalMs = 10_000;

  /**
   * Number of consecutive monitor cycles an existing consumer must be active before a new
   * consumer thread is spawned.
   *
   * <p>Maps to {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer#setConsecutiveActiveTrigger}.
   * Lower values allow faster scale-up. Defaults to {@code 10} (Spring's own default).
   */
  private int consecutiveActiveTrigger = 10;

  /**
   * Minimum time in milliseconds between stopping two consecutive consumer threads during
   * scale-down.
   *
   * <p>Maps to {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer#setStopConsumerMinInterval}.
   * Controls how quickly the container shrinks back toward {@code concurrentConsumers} when
   * messages stop arriving. Only one consumer is removed per this interval regardless of how
   * many qualify as idle simultaneously. Defaults to {@code 60 000 ms} (Spring's own default).
   */
  private long stopConsumerMinIntervalMs = 60_000;

  /**
   * Number of consecutive idle receive cycles a consumer thread must observe before it
   * nominates itself for removal.
   *
   * <p>Maps to {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer#setConsecutiveIdleTrigger}.
   * Each idle cycle lasts up to {@code receiveTimeout} milliseconds (Spring default: 1 000 ms).
   * A single received message resets the idle counter to zero. Defaults to {@code 10}
   * (Spring's own default), giving an effective idle qualification time of ~10 seconds.
   */
  private int consecutiveIdleTrigger = 10;

  /**
   * Maximum number of delivery attempts performed by the Spring Retry interceptor before
   * the message is sent to the dead-letter exchange.
   * Set to {@code 0} to disable the retry interceptor entirely.
   */
  private int retryMaxAttempts = 3;

  /**
   * Initial back-off interval in milliseconds between retry attempts.
   */
  private long retryInitialIntervalMs = 1000;

  /**
   * Multiplier applied to the back-off interval after each retry attempt.
   */
  private double retryMultiplier = 2.0;

  /**
   * Maximum back-off interval in milliseconds between retry attempts.
   */
  private long retryMaxIntervalMs = 30000;

  /**
   * Per-topic AMQP topology configurations. Each entry maps one Camunda topic name to the
   * queue, exchange, and routing key that carry its external task notifications.
   * At least one entry is required when {@code enabled=true}.
   */
  private List<TopicConfig> topics = new ArrayList<>();

  // -------------------------------------------------------------------------
  // Per-topic topology configuration
  // -------------------------------------------------------------------------

  /**
   * AMQP topology configuration for a single Camunda topic.
   *
   * <p>The {@code topicName} must match the value of the
   * {@link org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription} annotation
   * on the handler bean that processes tasks for this topic.
   */
  @Getter
  @Setter
  public static class TopicConfig {

    /**
     * Camunda topic name this configuration applies to.
     * Used to look up the matching {@link org.camunda.bpm.client.task.ExternalTaskHandler}
     * bean and to route incoming messages. Required.
     */
    private String topicName;

    /**
     * Name of the RabbitMQ queue to consume external task notification messages from.
     * Required.
     */
    private String queueName;

    /**
     * Name of the topic exchange the queue is bound to.
     * Required — used to declare the exchange and binding on startup.
     */
    private String exchangeName;

    /**
     * Routing key used when binding the queue to the exchange.
     * Typically matches the Camunda topic name (e.g. {@code sign-task}).
     * Defaults to {@code #} (matches all routing keys on the exchange) when not set.
     */
    private String routingKey = "#";

    /**
     * Optional dead-letter exchange name for this topic's queue. When set, NACK'd
     * (no-requeue) messages are routed to this exchange for inspection or replay.
     */
    private String deadLetterExchange;
  }
}
