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

package com.epam.digital.data.platform.taskworker.auth;

import com.epam.digital.data.platform.taskworker.auth.provider.KeycloakAuthProvider;
import org.camunda.bpm.client.ExternalTaskClientBuilder;
import org.camunda.bpm.client.interceptor.ClientRequestInterceptor;
import org.camunda.bpm.client.spring.boot.starter.ClientProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DdmPropertiesAwareClientFactoryTest {

  @Mock
  private ApplicationContext applicationContext;

  @Mock
  private KeycloakAuthProvider keycloakAuthProvider;

  @Mock
  private ClientProperties clientProperties;

  @Spy
  @InjectMocks
  private DdmPropertiesAwareClientFactory clientFactory;

  @Test
  @DisplayName("Should add Keycloak auth provider to request interceptors")
  void shouldAddKeycloakAuthProviderToInterceptors() {
    // Arrange
    when(applicationContext.getBean(ExternalTaskClientBuilder.class)).thenReturn(null);
    when(applicationContext.getBean(KeycloakAuthProvider.class)).thenReturn(keycloakAuthProvider);

    ReflectionTestUtils.setField(clientFactory, "clientProperties", clientProperties);
    List<ClientRequestInterceptor> interceptors = new ArrayList<>();
    when(clientFactory.getRequestInterceptors()).thenReturn(interceptors);

    // Act
    clientFactory.afterPropertiesSet();

    // Assert
    verify(clientFactory).applyPropertiesFrom(clientProperties);
    verify(clientFactory).getRequestInterceptors();
    assertTrue(interceptors.contains(keycloakAuthProvider),
        "Keycloak auth provider should be added to interceptors");
  }
}