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
import com.epam.digital.data.platform.taskworker.tracing.client.TracingClientFactory;
import org.camunda.bpm.client.ExternalTaskClientBuilder;
import org.springframework.context.ApplicationContext;

/**
 * Custom implementation of the Camunda PropertiesAwareClientFactory that adds
 * authentication capabilities to the external task client.
 * <p>
 * This factory extends the standard client factory and adds a Keycloak authentication
 * request interceptor to authenticate requests to the Camunda engine.
 */
public class DdmPropertiesAwareClientFactory extends TracingClientFactory {

  public DdmPropertiesAwareClientFactory(
      ApplicationContext applicationContext) {
    super(applicationContext);
  }

  /**
   * Initializes this factory after its properties have been set.
   * Applies client properties and adds the Keycloak authentication provider
   * as a request interceptor to the client.
   */
  @Override
  public void afterPropertiesSet() {
    this.clientBuilder = applicationContext.getBean(ExternalTaskClientBuilder.class);
    applyPropertiesFrom(clientProperties);
    var authProvider = applicationContext.getBean(KeycloakAuthProvider.class);
    getRequestInterceptors().add(authProvider);
  }
}
