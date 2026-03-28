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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.observation.tck.TestObservationRegistry;
import io.micrometer.observation.tck.TestObservationRegistryAssert;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.camunda.bpm.client.impl.RequestDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TracingRequestExecutor Tests")
class TracingRequestExecutorTest {

  @Mock
  private HttpClient httpClient;

  @Mock
  private ObjectMapper objectMapper;

  @Mock
  private Tracer tracer;

  @Mock
  private ClassicHttpRequest httpRequest;

  @Mock
  private Span span;

  @Mock
  private TraceContext traceContext;

  @Mock
  private RequestDto requestDto;

  @Captor
  private ArgumentCaptor<String> headerValueCaptor;

  private TestObservationRegistry observationRegistry;
  private TracingRequestExecutor tracingExecutor;

  @BeforeEach
  void setUp() {
    observationRegistry = TestObservationRegistry.create();
    tracingExecutor = new TracingRequestExecutor(httpClient, objectMapper, observationRegistry, tracer);

    // Setup common mock behaviors
    lenient().when(httpRequest.getMethod()).thenReturn("GET");
    lenient().when(httpRequest.getRequestUri()).thenReturn("http://camunda:8080/engine-rest/external-task/fetchAndLock");

    // Clear MDC before each test
    MDC.clear();
  }

  @AfterEach
  void tearDown() {
    MDC.clear();
  }

  @Nested
  @DisplayName("Execute Request Tests")
  class ExecuteRequestTests {

    @Test
    @DisplayName("Should execute request with observation and B3 headers when span is sampled")
    void shouldExecuteRequestWithObservationAndB3HeadersWhenSpanIsSampled() throws IOException {
      // given
      String expectedResponse = "test-response";
      MDC.put("traceId", "test-trace-id");
      MDC.put("spanId", "test-span-id");

      when(tracer.currentSpan()).thenReturn(span);
      when(span.context()).thenReturn(traceContext);
      when(traceContext.sampled()).thenReturn(true);

      doReturn(expectedResponse).when(httpClient).execute(eq(httpRequest), any(HttpClientResponseHandler.class));

      // when
      String result = invokeProtectedExecuteRequest(tracingExecutor, httpRequest);

      // then
      assertEquals(expectedResponse, result);

      // Verify B3 headers were added
      verify(httpRequest).addHeader("X-B3-TraceId", "test-trace-id");
      verify(httpRequest).addHeader("X-B3-ParentSpanId", "test-span-id");
      verify(httpRequest).addHeader("X-B3-Sampled", "1");

      // Verify observation
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.engine.http.request")
          .that()
          .hasLowCardinalityKeyValue("http.method", "GET")
          .hasHighCardinalityKeyValue("http.uri", "http://camunda:8080/engine-rest/external-task/fetchAndLock")
          .hasBeenStarted()
          .hasBeenStopped();
    }

    @Test
    @DisplayName("Should execute request with sampled=0 when span is not sampled")
    void shouldExecuteRequestWithSampledZeroWhenSpanIsNotSampled() throws IOException {
      // given
      String expectedResponse = "test-response";
      MDC.put("traceId", "test-trace-id");
      MDC.put("spanId", "test-span-id");

      when(tracer.currentSpan()).thenReturn(span);
      when(span.context()).thenReturn(traceContext);
      when(traceContext.sampled()).thenReturn(false);

      doReturn(expectedResponse).when(httpClient).execute(eq(httpRequest), any(HttpClientResponseHandler.class));

      // when
      invokeProtectedExecuteRequest(tracingExecutor, httpRequest);

      // then
      verify(httpRequest).addHeader("X-B3-Sampled", "0");
    }

    @Test
    @DisplayName("Should execute request with sampled=0 when no current span")
    void shouldExecuteRequestWithSampledZeroWhenNoCurrentSpan() throws IOException {
      // given
      String expectedResponse = "test-response";
      MDC.put("traceId", "test-trace-id");
      MDC.put("spanId", "test-span-id");

      when(tracer.currentSpan()).thenReturn(null);

      doReturn(expectedResponse).when(httpClient).execute(eq(httpRequest), any(HttpClientResponseHandler.class));

      // when
      invokeProtectedExecuteRequest(tracingExecutor, httpRequest);

      // then
      verify(httpRequest).addHeader("X-B3-Sampled", "0");
    }

    @Test
    @DisplayName("Should handle null MDC values")
    void shouldHandleNullMdcValues() throws IOException {
      // given
      String expectedResponse = "test-response";
      // MDC is empty (null values)

      when(tracer.currentSpan()).thenReturn(span);
      when(span.context()).thenReturn(traceContext);
      when(traceContext.sampled()).thenReturn(true);

      doReturn(expectedResponse).when(httpClient).execute(eq(httpRequest), any(HttpClientResponseHandler.class));

      // when
      invokeProtectedExecuteRequest(tracingExecutor, httpRequest);

      // then
      verify(httpRequest).addHeader("X-B3-TraceId", null);
      verify(httpRequest).addHeader("X-B3-ParentSpanId", null);
      verify(httpRequest).addHeader("X-B3-Sampled", "1");
    }

    @Test
    @DisplayName("Should handle different HTTP methods and URIs")
    void shouldHandleDifferentHttpMethodsAndUris() throws IOException {
      // given
      when(httpRequest.getMethod()).thenReturn("POST");
      when(httpRequest.getRequestUri()).thenReturn("http://camunda:8080/engine-rest/external-task/complete");

      doReturn("response").when(httpClient).execute(eq(httpRequest), any(HttpClientResponseHandler.class));

      // when
      invokeProtectedExecuteRequest(tracingExecutor, httpRequest);

      // then
      TestObservationRegistryAssert.assertThat(observationRegistry)
          .hasObservationWithNameEqualTo("camunda.engine.http.request")
          .that()
          .hasLowCardinalityKeyValue("http.method", "POST")
          .hasHighCardinalityKeyValue("http.uri", "http://camunda:8080/engine-rest/external-task/complete");
    }
  }

  @Nested
  @DisplayName("Post Request Tests")
  class PostRequestTests {

    @Test
    @DisplayName("Should execute POST request with public visibility")
    void shouldExecutePostRequestWithPublicVisibility() throws IOException {
      // given
      String resourceUrl = "http://camunda:8080/engine-rest/external-task/complete";
      String expectedResponse = "completion-response";

      doReturn(expectedResponse).when(httpClient).execute(any(ClassicHttpRequest.class), any(HttpClientResponseHandler.class));

      // when
      String result = tracingExecutor.postRequest(resourceUrl, requestDto, String.class);

      // then
      assertEquals(expectedResponse, result);
      verify(httpClient).execute(any(ClassicHttpRequest.class), any(HttpClientResponseHandler.class));
    }
  }

  // Helper method to invoke protected executeRequest method
  @SuppressWarnings("unchecked")
  private <T> T invokeProtectedExecuteRequest(TracingRequestExecutor executor,
                                              ClassicHttpRequest request) {
    try {
      java.lang.reflect.Method method = TracingRequestExecutor.class
          .getDeclaredMethod("executeRequest", ClassicHttpRequest.class, Class.class);
      method.setAccessible(true);
      return (T) method.invoke(executor, request, String.class);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }
}