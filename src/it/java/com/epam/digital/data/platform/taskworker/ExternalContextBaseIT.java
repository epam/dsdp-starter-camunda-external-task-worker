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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;

import com.epam.digital.data.platform.encoder.ExternalContextEncoder;
import com.epam.digital.data.platform.taskworker.config.ExternalContextWireMockConfig;
import com.epam.digital.data.platform.taskworker.config.TestConfig;
import com.github.tomakehurst.wiremock.WireMockServer;
import feign.RequestTemplate;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = {
    ExternalTaskHandlerAutoConfiguration.class,
    ExternalContextWireMockConfig.class,
    TestConfig.class,
    BaseIT.TestTaskHandler.class,
    CacheAutoConfiguration.class,
    JacksonAutoConfiguration.class
})
@ImportAutoConfiguration(FeignAutoConfiguration.class)
@ActiveProfiles({"test", "mongo"})
public abstract class ExternalContextBaseIT extends BaseIT {

  @Autowired
  @Qualifier("externalContextMockServer")
  protected WireMockServer externalContextMockServer;

  private ExternalContextEncoder encoder;

  @BeforeEach
  @Override
  public void setUp() {
    super.setUp();
    encoder = new ExternalContextEncoder(jsonMapper);
  }

  protected String encodeBody(Object value) {
    var template = new RequestTemplate();
    Type type = (value == null) ? Object.class : value.getClass();
    encoder.encode(value, type, template);
    return new String(template.body(), StandardCharsets.UTF_8);
  }

  protected void mockExternalContextGetVar(String key, Object value) {
    externalContextMockServer.stubFor(
        get(urlPathMatching(String.format("/v1alpha/applications/[^/]+/vars/%s", key)))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(encodeBody(value)))
    );
  }

  protected void mockExternalContextPutVar() {
    externalContextMockServer.stubFor(
        put(urlPathMatching("/v1alpha/applications/[^/]+/vars/[^/]+"))
            .willReturn(ok())
    );
  }
}