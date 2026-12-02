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

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.AMQP;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.connection.Connection;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.io.IOException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Test configuration that provides a fully mocked RabbitMQ {@link ConnectionFactory}.
 *
 * <p>This allows the Spring context to start with {@code external-task.rabbitmq.enabled=true}
 * (which creates a {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer}
 * and a {@link org.springframework.amqp.rabbit.core.RabbitAdmin} that declares the queue,
 * exchange, and binding) without requiring a real RabbitMQ broker. The IT test then invokes
 * the listener directly by calling {@code listener.onMessage(...)}.
 */
@TestConfiguration
public class RabbitMqTestConfig {

  /**
   * Returns a Mockito mock {@link ConnectionFactory} whose {@code createConnection()} returns
   * a mock {@link Connection} that in turn returns a mock {@link Channel}.
   *
   * <p>The channel mock stubs {@code queueDeclare} to return a non-null
   * {@link com.rabbitmq.client.AMQP.Queue.DeclareOk} so that {@link org.springframework.amqp.rabbit.core.RabbitAdmin}
   * can complete topology declaration without a NullPointerException.
   *
   * @return a mocked connection factory
   * @throws IOException never thrown; declared for mock setup compatibility
   */
  @Bean
  public ConnectionFactory connectionFactory() throws IOException {
    var declareOk = Mockito.mock(AMQP.Queue.DeclareOk.class);
    when(declareOk.getQueue()).thenReturn("test-external-tasks");

    var channel = Mockito.mock(Channel.class);
    when(channel.isOpen()).thenReturn(true);
    when(channel.queueDeclare(anyString(), anyBoolean(), anyBoolean(), anyBoolean(), any()))
        .thenReturn(declareOk);

    var connection = Mockito.mock(Connection.class);
    when(connection.isOpen()).thenReturn(true);
    when(connection.createChannel(anyBoolean())).thenReturn(channel);

    var factory = Mockito.mock(ConnectionFactory.class);
    when(factory.createConnection()).thenReturn(connection);

    return factory;
  }
}
