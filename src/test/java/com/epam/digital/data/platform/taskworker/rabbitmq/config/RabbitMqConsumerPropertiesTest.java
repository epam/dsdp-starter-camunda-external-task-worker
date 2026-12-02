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

import com.epam.digital.data.platform.taskworker.rabbitmq.config.RabbitMqConsumerProperties.TopicConfig;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link RabbitMqConsumerProperties} and its nested {@link TopicConfig}
 * verifying that all default values are correct and the class does not require any mandatory
 * initialization.
 */
@DisplayName("RabbitMqConsumerProperties")
class RabbitMqConsumerPropertiesTest {

  @Nested
  @DisplayName("top-level properties")
  class TopLevel {

    @Test
    @DisplayName("should have enabled=false by default so existing deployments are unaffected")
    void shouldHaveEnabledFalseByDefault() {
      assertThat(new RabbitMqConsumerProperties().isEnabled()).isFalse();
    }

    @Test
    @DisplayName("should have an empty topics list by default")
    void shouldHaveEmptyTopicsListByDefault() {
      assertThat(new RabbitMqConsumerProperties().getTopics()).isEmpty();
    }

    @Test
    @DisplayName("should have sensible concurrency defaults")
    void shouldHaveSensibleConcurrencyDefaults() {
      var props = new RabbitMqConsumerProperties();
      assertThat(props.getConcurrentConsumers()).isEqualTo(1);
      assertThat(props.getMaxConcurrentConsumers()).isEqualTo(5);
      assertThat(props.getPrefetchCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("should have Spring-default values for startConsumerMinIntervalMs and consecutiveActiveTrigger")
    void shouldHaveAggressiveScaleUpDefaults() {
      var props = new RabbitMqConsumerProperties();
      assertThat(props.getStartConsumerMinIntervalMs()).isEqualTo(10_000L);
      assertThat(props.getConsecutiveActiveTrigger()).isEqualTo(10);
    }

    @Test
    @DisplayName("should have Spring-default values for stopConsumerMinIntervalMs and consecutiveIdleTrigger")
    void shouldHaveSpringDefaultScaleDownValues() {
      var props = new RabbitMqConsumerProperties();
      assertThat(props.getStopConsumerMinIntervalMs()).isEqualTo(60_000L);
      assertThat(props.getConsecutiveIdleTrigger()).isEqualTo(10);
    }

    @Test
    @DisplayName("should have sensible retry defaults")
    void shouldHaveSensibleRetryDefaults() {
      var props = new RabbitMqConsumerProperties();
      assertThat(props.getRetryMaxAttempts()).isEqualTo(3);
      assertThat(props.getRetryInitialIntervalMs()).isEqualTo(1000L);
      assertThat(props.getRetryMultiplier()).isEqualTo(2.0);
      assertThat(props.getRetryMaxIntervalMs()).isEqualTo(30000L);
    }

    @Test
    @DisplayName("should allow mutating all top-level fields via setters")
    void shouldAllowMutatingTopLevelFields() {
      var props = getRabbitMqConsumerProperties();

      assertThat(props.isEnabled()).isTrue();
      assertThat(props.getConcurrentConsumers()).isEqualTo(2);
      assertThat(props.getMaxConcurrentConsumers()).isEqualTo(10);
      assertThat(props.getPrefetchCount()).isEqualTo(5);
      assertThat(props.getStartConsumerMinIntervalMs()).isEqualTo(200L);
      assertThat(props.getConsecutiveActiveTrigger()).isEqualTo(2);
      assertThat(props.getStopConsumerMinIntervalMs()).isEqualTo(5_000L);
      assertThat(props.getConsecutiveIdleTrigger()).isEqualTo(3);
      assertThat(props.getRetryMaxAttempts()).isEqualTo(5);
      assertThat(props.getRetryInitialIntervalMs()).isEqualTo(500L);
      assertThat(props.getRetryMultiplier()).isEqualTo(1.5);
      assertThat(props.getRetryMaxIntervalMs()).isEqualTo(60000L);
      assertThat(props.getTopics()).hasSize(1);
      assertThat(props.getTopics().get(0).getTopicName()).isEqualTo("my-topic");
    }

    private static @NonNull RabbitMqConsumerProperties getRabbitMqConsumerProperties() {
      var props = new RabbitMqConsumerProperties();
      props.setEnabled(true);
      props.setConcurrentConsumers(2);
      props.setMaxConcurrentConsumers(10);
      props.setPrefetchCount(5);
      props.setStartConsumerMinIntervalMs(200L);
      props.setConsecutiveActiveTrigger(2);
      props.setStopConsumerMinIntervalMs(5_000L);
      props.setConsecutiveIdleTrigger(3);
      props.setRetryMaxAttempts(5);
      props.setRetryInitialIntervalMs(500L);
      props.setRetryMultiplier(1.5);
      props.setRetryMaxIntervalMs(60000L);

      var topic = new TopicConfig();
      topic.setTopicName("my-topic");
      props.setTopics(List.of(topic));
      return props;
    }
  }

  @Nested
  @DisplayName("TopicConfig defaults")
  class TopicConfigDefaults {

    @Test
    @DisplayName("should have null topicName by default")
    void shouldHaveNullTopicNameByDefault() {
      assertThat(new TopicConfig().getTopicName()).isNull();
    }

    @Test
    @DisplayName("should have null queueName by default")
    void shouldHaveNullQueueNameByDefault() {
      assertThat(new TopicConfig().getQueueName()).isNull();
    }

    @Test
    @DisplayName("should have null exchangeName by default")
    void shouldHaveNullExchangeNameByDefault() {
      assertThat(new TopicConfig().getExchangeName()).isNull();
    }

    @Test
    @DisplayName("should have '#' routingKey by default (matches all routing keys on the exchange)")
    void shouldHaveWildcardRoutingKeyByDefault() {
      assertThat(new TopicConfig().getRoutingKey()).isEqualTo("#");
    }

    @Test
    @DisplayName("should have null deadLetterExchange by default")
    void shouldHaveNullDeadLetterExchangeByDefault() {
      assertThat(new TopicConfig().getDeadLetterExchange()).isNull();
    }
  }

  @Nested
  @DisplayName("TopicConfig setters")
  class TopicConfigSetters {

    @Test
    @DisplayName("should allow mutating all TopicConfig fields via setters")
    void shouldAllowMutatingAllFields() {
      var topic = new TopicConfig();
      topic.setTopicName("sign-task");
      topic.setQueueName("bpm.external-tasks.sign-task");
      topic.setExchangeName("bpm.external-tasks");
      topic.setRoutingKey("sign-task");
      topic.setDeadLetterExchange("bpm.dlx");

      assertThat(topic.getTopicName()).isEqualTo("sign-task");
      assertThat(topic.getQueueName()).isEqualTo("bpm.external-tasks.sign-task");
      assertThat(topic.getExchangeName()).isEqualTo("bpm.external-tasks");
      assertThat(topic.getRoutingKey()).isEqualTo("sign-task");
      assertThat(topic.getDeadLetterExchange()).isEqualTo("bpm.dlx");
    }
  }
}
