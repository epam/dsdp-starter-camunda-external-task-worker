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

import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.ExternalTaskClientBuilder;
import org.camunda.bpm.client.backoff.BackoffStrategy;
import org.camunda.bpm.client.interceptor.ClientRequestInterceptor;
import org.camunda.bpm.client.spring.boot.starter.ClientProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TracingClientFactory Tests")
class TracingClientFactoryTest {

  @Mock
  private ApplicationContext applicationContext;

  @Mock
  private ExternalTaskClientBuilder clientBuilder;

  @Mock
  private ExternalTaskClient externalTaskClient;

  @Mock
  private BackoffStrategy backoffStrategy;

  private TracingClientFactory factory;
  private ClientProperties clientProperties;

  @BeforeEach
  void setUp() {
    factory = new TracingClientFactory(applicationContext);

    Mockito.when(applicationContext.getBean(ExternalTaskClientBuilder.class)).thenReturn(clientBuilder);

    // Setup client configuration
    clientProperties = new ClientProperties();
    ReflectionTestUtils.setField(factory, "clientProperties", clientProperties);
  }

  @Test
  @DisplayName("Should configure all properties when provided")
  void shouldConfigureAllPropertiesWhenProvided() throws Exception {
    // given - setup complete configuration
    var mockClientRequestInterceptor = mock(ClientRequestInterceptor.class);
    factory.setRequestInterceptors(List.of(mockClientRequestInterceptor));

    clientProperties.setBaseUrl("http://camunda:8080/engine-rest");
    clientProperties.setWorkerId("complete-worker");
    clientProperties.setMaxTasks(20);
    clientProperties.setUsePriority(false);
    clientProperties.setDefaultSerializationFormat("application/json");
    clientProperties.setDateFormat("yyyy-MM-dd");
    clientProperties.setAsyncResponseTimeout(45000L);
    clientProperties.setLockDuration(90000L);
    clientProperties.setDisableAutoFetching(true);
    clientProperties.setDisableBackoffStrategy(true);
    ReflectionTestUtils.setField(factory, "backoffStrategy", backoffStrategy);
    when(clientBuilder.build()).thenReturn(externalTaskClient);
    factory.afterPropertiesSet();

    // when
    ExternalTaskClient result = factory.getObject();

    // then
    InOrder inOrder = inOrder(clientBuilder);
    inOrder.verify(clientBuilder).baseUrl("http://camunda:8080/engine-rest");
    inOrder.verify(clientBuilder).workerId("complete-worker");
    inOrder.verify(clientBuilder).addInterceptor(mockClientRequestInterceptor);
    inOrder.verify(clientBuilder).maxTasks(20);
    inOrder.verify(clientBuilder).usePriority(false);
    inOrder.verify(clientBuilder).defaultSerializationFormat("application/json");
    inOrder.verify(clientBuilder).dateFormat("yyyy-MM-dd");
    inOrder.verify(clientBuilder).asyncResponseTimeout(45000L);
    inOrder.verify(clientBuilder).lockDuration(90000L);
    inOrder.verify(clientBuilder).disableAutoFetching();
    inOrder.verify(clientBuilder).disableBackoffStrategy();
    inOrder.verify(clientBuilder).backoffStrategy(backoffStrategy);
    inOrder.verify(clientBuilder).build();

    assertSame(externalTaskClient, result);
  }

  @Test
  @DisplayName("Should configure default properties")
  void shouldConfigureDefaultProperties() throws Exception {
    // given - no configuration
    when(clientBuilder.build()).thenReturn(externalTaskClient);
    factory.afterPropertiesSet();

    // when
    ExternalTaskClient result = factory.getObject();

    // then

    verify(clientBuilder, never()).baseUrl(anyString());
    verify(clientBuilder, never()).workerId(anyString());
    verify(clientBuilder, never()).addInterceptor(any());
    verify(clientBuilder, never()).maxTasks(anyInt());
    verify(clientBuilder, never()).usePriority(anyBoolean());
    verify(clientBuilder, never()).defaultSerializationFormat(anyString());
    verify(clientBuilder, never()).dateFormat(anyString());
    verify(clientBuilder, never()).asyncResponseTimeout(anyLong());
    verify(clientBuilder, never()).lockDuration(anyLong());
    verify(clientBuilder, never()).disableAutoFetching();
    verify(clientBuilder, never()).disableBackoffStrategy();
    verify(clientBuilder, never()).backoffStrategy(backoffStrategy);
    verify(clientBuilder).build();


    assertSame(externalTaskClient, result);
  }

  @Test
  @DisplayName("Should configure default properties with configured boolean properties")
  void shouldConfigureDefaultPropertiesWithBooleanProperties() throws Exception {
    // given - no configuration
    clientProperties.setUsePriority(true);
    clientProperties.setDisableAutoFetching(false);
    clientProperties.setDisableBackoffStrategy(false);
    when(clientBuilder.build()).thenReturn(externalTaskClient);
    factory.afterPropertiesSet();

    // when
    ExternalTaskClient result = factory.getObject();

    // then

    verify(clientBuilder, never()).baseUrl(anyString());
    verify(clientBuilder, never()).workerId(anyString());
    verify(clientBuilder, never()).addInterceptor(any());
    verify(clientBuilder, never()).maxTasks(anyInt());
    verify(clientBuilder, never()).usePriority(anyBoolean());
    verify(clientBuilder, never()).defaultSerializationFormat(anyString());
    verify(clientBuilder, never()).dateFormat(anyString());
    verify(clientBuilder, never()).asyncResponseTimeout(anyLong());
    verify(clientBuilder, never()).lockDuration(anyLong());
    verify(clientBuilder, never()).disableAutoFetching();
    verify(clientBuilder, never()).disableBackoffStrategy();
    verify(clientBuilder, never()).backoffStrategy(backoffStrategy);
    verify(clientBuilder).build();


    assertSame(externalTaskClient, result);
  }
}