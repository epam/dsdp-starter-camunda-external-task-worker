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
import org.camunda.bpm.client.interceptor.ClientRequestContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.stream.Stream;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KeycloakAuthProviderTest {

  private static final String ACCESS_TOKEN_HEADER = "X-Access-Token";

  @Mock
  private IdmService idmService;
  
  @Mock
  private ClientRequestContext requestContext;

  @InjectMocks
  private KeycloakAuthProvider keycloakAuthProvider;

  static Stream<Arguments> tokenTestCases() {
    return Stream.of(
        Arguments.of("test-access-token", "Valid access token"),
        Arguments.of(null, "Null token"),
        Arguments.of("", "Empty token")
    );
  }

  @ParameterizedTest(name = "Should handle {1}")
  @MethodSource("tokenTestCases")
  @DisplayName("Should correctly handle different token values")
  void shouldHandleTokenCases(String token, String testDescription) {
    // given
    when(idmService.getClientAccessToken()).thenReturn(token);
    
    // when
    keycloakAuthProvider.intercept(requestContext);
    
    // then
    verify(idmService).getClientAccessToken();
    verify(requestContext).addHeader(ACCESS_TOKEN_HEADER, token);
  }
}