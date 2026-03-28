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

package com.epam.digital.data.platform.taskworker.auth.provider;

import com.epam.digital.data.platform.integration.idm.service.IdmService;
import lombok.RequiredArgsConstructor;
import org.camunda.bpm.client.interceptor.ClientRequestContext;
import org.camunda.bpm.client.interceptor.ClientRequestInterceptor;
import org.springframework.lang.NonNull;

/**
 * Interceptor implementation that adds Keycloak authentication token to external task worker requests.
 * Uses system-user credentials to obtain an access token from the IdM (Identity Management) service
 * and adds it as a header to each request to the Camunda engine.
 */
@RequiredArgsConstructor
public class KeycloakAuthProvider implements ClientRequestInterceptor {

  private static final String ACCESS_TOKEN_HEADER = "X-Access-Token";

  private final IdmService idmService;

  /**
   * Intercepts client requests to the Camunda engine and adds a system user access token.
   * The token is added in the X-Access-Token header to authenticate the request.
   *
   * @param requestContext The request context containing headers to be modified.
   */
  @Override
  public void intercept(@NonNull ClientRequestContext requestContext) {
    requestContext.addHeader(ACCESS_TOKEN_HEADER, idmService.getClientAccessToken());
  }
}
