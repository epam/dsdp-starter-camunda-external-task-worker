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

package com.epam.digital.data.platform.taskworker;

import com.epam.digital.data.platform.storage.context.service.ApplicationContextService;
import com.epam.digital.data.platform.taskworker.config.TestConfig;
import com.epam.digital.data.platform.taskworker.exception.ExternalTaskException;
import com.epam.digital.data.platform.taskworker.exception.RetryableRuntimeException;
import com.epam.digital.data.platform.taskworker.handler.AbstractExternalTaskHandler;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.VerificationException;
import com.github.tomakehurst.wiremock.http.RequestMethod;
import com.github.tomakehurst.wiremock.matching.EqualToPattern;
import com.github.tomakehurst.wiremock.matching.UrlPattern;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.micrometer.observation.ObservationRegistry;
import org.camunda.bpm.client.ExternalTaskClient;
import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.camunda.bpm.client.task.impl.ExternalTaskImpl;
import org.camunda.bpm.client.task.impl.dto.BpmnErrorRequestDto;
import org.camunda.bpm.client.task.impl.dto.CompleteRequestDto;
import org.camunda.bpm.client.task.impl.dto.FailureRequestDto;
import org.camunda.bpm.client.variable.impl.TypedValueField;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.stereotype.Component;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathTemplate;
import static com.github.tomakehurst.wiremock.matching.RequestPatternBuilder.newRequestPattern;

@SpringBootTest(classes = {
    ExternalTaskHandlerAutoConfiguration.class,
    TestConfig.class,
    BaseIT.TestTaskHandler.class,
    CacheAutoConfiguration.class,
    JacksonAutoConfiguration.class
})
@ActiveProfiles("test")
@AutoConfigureMetrics
@AutoConfigureTracing
@EnableCaching
public abstract class BaseIT {

  protected static final String PROCESS_INSTANCE_ID = "test-process-instance";
  protected static final String PROCESS_DEFINITION_ID = "test-process-definition-id";
  protected static final String PROCESS_DEFINITION_KEY = "test-process-definition";
  protected static final String WORKER_ID = "test-worker";
  protected static final String TASK_ID = "test-task-id";

  @Autowired
  protected ApplicationContextService applicationContextService;
  @Autowired
  protected WireMockServer camundaMockServer;
  @Autowired
  protected JsonMapper jsonMapper;
  @Autowired
  protected ExternalTaskClient client;

  protected ExternalTaskImpl externalTask;

  @BeforeEach
  public void setUp() {
    externalTask = new ExternalTaskImpl();
    externalTask.setTopicName("test-task");
    externalTask.setId(TASK_ID);
    externalTask.setProcessInstanceId(PROCESS_INSTANCE_ID);
    externalTask.setProcessDefinitionId(PROCESS_DEFINITION_ID);
    externalTask.setWorkerId(WORKER_ID);
    externalTask.setProcessDefinitionKey(PROCESS_DEFINITION_KEY);
  }

  @AfterEach
  public void tearDown() {
    camundaMockServer.resetAll();
    client.stop();
  }

  protected void mockFetchAndLock() {
    stubFor(post(urlEqualTo("/api/external-task/fetchAndLock"))
        .inScenario("fetchAndLock")
        .whenScenarioStateIs(Scenario.STARTED)
        .willSetStateTo("Returned")
        .willReturn(aResponse()
            .withStatus(200)
            .withHeader("Content-Type", "application/json")
            .withBody(jsonMapper.writeValueAsString(List.of(externalTask)))));

    stubFor(post(urlEqualTo("/api/external-task/fetchAndLock"))
        .inScenario("fetchAndLock")
        .whenScenarioStateIs("Returned")
        .willReturn(aResponse()
            .withStatus(200)
            .withHeader("Content-Type", "application/json")
            .withBody(jsonMapper.writeValueAsString(List.of()))));
  }

  protected void mockComplete() {
    stubFor(post(urlPathTemplate(String.format("/api/external-task/%s/complete", externalTask.getId())))
        .willReturn(aResponse().withStatus(204)));
  }

  protected void mockBpmnError() {
    stubFor(post(urlPathTemplate(String.format("/api/external-task/%s/bpmnError", externalTask.getId())))
        .willReturn(aResponse().withStatus(204)));
  }

  protected void mockFailure() {
    stubFor(post(urlPathTemplate(String.format("/api/external-task/%s/failure", externalTask.getId())))
        .willReturn(aResponse().withStatus(204)));
  }

  protected boolean verifyComplete(CompleteRequestDto completeRequestDto) {
    try {
      var urlPattern = new UrlPattern(new EqualToPattern(String.format("/api/external-task/%s/complete", externalTask.getId())), false);
      camundaMockServer.verify(newRequestPattern(RequestMethod.POST, urlPattern)
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(completeRequestDto))));
      return true;
    } catch (VerificationException e) {
      return false;
    }
  }

  protected void verifyCompleteNeverCalled() {
    var urlPattern = new UrlPattern(new EqualToPattern(String.format("/api/external-task/%s/complete", externalTask.getId())), false);
    camundaMockServer.verify(0, newRequestPattern(RequestMethod.POST, urlPattern));
  }

  protected void verifyBpmnErrorNeverCalled() {
    var urlPattern = new UrlPattern(new EqualToPattern(String.format("/api/external-task/%s/bpmnError", externalTask.getId())), false);
    camundaMockServer.verify(0, newRequestPattern(RequestMethod.POST, urlPattern));
  }

  protected boolean verifyBpmnError(BpmnErrorRequestDto errorRequestDto) {
    try {
      var urlPattern = new UrlPattern(new EqualToPattern(String.format("/api/external-task/%s/bpmnError", externalTask.getId())), false);
      camundaMockServer.verify(newRequestPattern(RequestMethod.POST, urlPattern)
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(errorRequestDto))));
      return true;
    } catch (VerificationException e) {
      return false;
    }
  }

  protected boolean verifyFailure(FailureRequestDto failureRequestDto) {
    try {
      var urlPattern = new UrlPattern(new EqualToPattern(String.format("/api/external-task/%s/failure", externalTask.getId())), false);
      camundaMockServer.verify(newRequestPattern(RequestMethod.POST, urlPattern)
          .withRequestBody(equalToJson(jsonMapper.writeValueAsString(failureRequestDto))));
      return true;
    } catch (VerificationException e) {
      return false;
    }
  }

  protected TypedValueField toTypedValue(String value) {
    return toTypedValue(value, "String");
  }

  protected TypedValueField toTypedValue(int value) {
    return toTypedValue(value, "Integer");
  }

  protected TypedValueField toTypedValue(Object value, String type) {
    var typedValueField = new TypedValueField();
    typedValueField.setValue(value);
    typedValueField.setType(type);
    typedValueField.setValueInfo(Map.of());
    return typedValueField;
  }

  /**
   * Implementation of AbstractExternalTaskHandler for testing.
   */
  @Component
  @ExternalTaskSubscription("test-task")
  public static class TestTaskHandler extends AbstractExternalTaskHandler {

    public TestTaskHandler(ApplicationContextService applicationContextService, ObservationRegistry observationRegistry) {
      super(applicationContextService, observationRegistry);
    }

    @Nullable
    @Override
    protected Map<String, Object> executeExternalTask(
        @NonNull ExternalTask externalTask,
        @NonNull ExternalTaskService externalTaskService) throws ExternalTaskException {
      // Get input variables
      String input = this.<String>resolveVariable(externalTask, "inputVar").orElse("default");

      // Handle crash test case
      if ("crash".equals(input)) {
        throw new RuntimeException("Simulated crash");
      }

      // Handle retryable crash test case
      if ("retryableCrash".equals(input)) {
        throw new RetryableRuntimeException(20000L, "Simulated crash");
      }

      // Set context variable
      applicationContextService.vars().put(externalTask.getProcessInstanceId(), "contextVar", input);

      // Process reference to a complex object if present
      if (externalTask.getVariable("payloadRef") != null) {
        Map<String, Object> payload = this.<Map<String, Object>>resolveVariable(externalTask, "payloadRef")
            .orElseThrow(() -> new ExternalTaskException("VARIABLE_NOT_FOUND",
                "Referenced variable not found in context"));

        Map<String, Object> result = new HashMap<>();
        result.put("processedName", ((String) payload.get("name")).toUpperCase());
        result.put("ageNextYear", (Integer) payload.get("age") + 1);
        return result;
      }

      // Process required variable if present
      String requiredVal = resolveRequiredVariable(externalTask, "requiredVar");
      Map<String, Object> result = new HashMap<>();
      result.put("requiredVarProcessed", requiredVal + "-processed");
      return result;
    }
  }
}
