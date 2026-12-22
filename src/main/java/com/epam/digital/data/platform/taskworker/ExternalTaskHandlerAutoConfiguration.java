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

package com.epam.digital.data.platform.taskworker;

import com.epam.digital.data.platform.taskworker.config.HttpConnectionPoolProperties;
import com.epam.digital.data.platform.taskworker.config.TaskExecutorProperties;
import com.epam.digital.data.platform.taskworker.rabbitmq.config.RabbitMqConsumerProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.ComponentScan;

/**
 * Spring Boot autoconfiguration for external task worker components and infrastructure.
 *
 * <p>This autoconfiguration class enables component scanning for external task handlers
 * and related infrastructure components within the taskworker package. It serves as the
 * entry point for Spring Boot's an autoconfiguration mechanism to discover and register
 * all external task processing components.
 *
 * <p>The configuration automatically discovers and registers:
 * <ul>
 *   <li>External task handlers extending {@code AbstractExternalTaskHandler}</li>
 *   <li>Async external task handlers extending {@code AbstractAsyncExternalTaskHandler}</li>
 *   <li>Tracing and observability infrastructure components</li>
 *   <li>Configuration classes for client builders and async processing</li>
 * </ul>
 *
 * <p>This class does not directly create any beans but enables the Spring framework
 * to discover and instantiate components through component scanning. Actual bean
 * creation is handled by the discovered configuration classes and component annotations.
 *
 * <p>To use this autoconfiguration, ensure that:
 * <ul>
 *   <li>The taskworker library is on the classpath</li>
 *   <li>Spring Boot autoconfiguration is enabled</li>
 *   <li>Required dependencies like Micrometer and Camunda client are available</li>
 * </ul>
 */
@AutoConfiguration
@ComponentScan
@EnableConfigurationProperties({TaskExecutorProperties.class, RabbitMqConsumerProperties.class, HttpConnectionPoolProperties.class})
public class ExternalTaskHandlerAutoConfiguration {
}