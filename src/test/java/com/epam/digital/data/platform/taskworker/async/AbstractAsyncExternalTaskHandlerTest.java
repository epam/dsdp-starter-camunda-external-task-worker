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

package com.epam.digital.data.platform.taskworker.async;

import com.epam.digital.data.platform.storage.context.service.ApplicationContextService;
import com.epam.digital.data.platform.taskworker.config.TaskExecutorProperties;
import com.epam.digital.data.platform.taskworker.exception.ExternalTaskException;
import io.micrometer.observation.ObservationRegistry;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractAsyncExternalTaskHandler Tests")
class AbstractAsyncExternalTaskHandlerTest {

  @Mock
  private ApplicationContextService applicationContextService;


  @Mock
  private ExternalTask externalTask;

  @Mock
  private ExternalTaskService externalTaskService;

  private TaskExecutorProperties taskExecutorProperties;
  private TestableAsyncHandler handler;

  @BeforeEach
  void setUp() {
    taskExecutorProperties = createDefaultTaskExecutorProperties();
    handler = new TestableAsyncHandler(applicationContextService, null, taskExecutorProperties);
  }

  @Nested
  @DisplayName("Constructor Tests")
  class ConstructorTests {

    @Test
    @DisplayName("Should create handler with valid configuration")
    void shouldCreateHandlerWithValidConfiguration() {
      // when & then
      assertNotNull(handler);
      assertNotNull(getExecutorService(handler));
      assertEquals(5, getExecutorService(handler).getCorePoolSize());
      assertEquals(10, getExecutorService(handler).getMaximumPoolSize());
    }

    @Test
    @DisplayName("Should create executor service with custom properties")
    void shouldCreateExecutorServiceWithCustomProperties() {
      // given
      var customHandler = getTestableAsyncHandler();

      // then
      ThreadPoolExecutor executor = getExecutorService(customHandler);
      assertEquals(3, executor.getCorePoolSize());
      assertEquals(6, executor.getMaximumPoolSize());
      assertEquals(15, executor.getQueue().remainingCapacity() + executor.getQueue().size());
      assertEquals(120, executor.getKeepAliveTime(TimeUnit.SECONDS));
      assertTrue(executor.allowsCoreThreadTimeOut());
    }

    private @NonNull TestableAsyncHandler getTestableAsyncHandler() {
      TaskExecutorProperties customProperties = new TaskExecutorProperties();
      customProperties.setCorePoolSize(3);
      customProperties.setMaxPoolSize(6);
      customProperties.setQueueCapacity(15);
      customProperties.setThreadNamePrefix("custom-");
      customProperties.setKeepAliveSeconds(120);
      customProperties.setAllowCoreThreadTimeout(true);

      // when
      return new TestableAsyncHandler(applicationContextService, null, customProperties);
    }
  }

  @Nested
  @DisplayName("Task Execution Tests")
  class TaskExecutionTests {

    @Test
    @DisplayName("Should execute task successfully in thread pool")
    void shouldExecuteTaskSuccessfullyInThreadPool() {
      // given
      handler.setExecutionResult(Map.of("result", "success"));

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      await().atMost(Duration.ofSeconds(10))
          .untilAsserted(() ->
              verify(externalTaskService).complete(externalTask, Map.of("result", "success"), Map.of())
          );
    }

    @Test
    @DisplayName("Should handle BPMN error in async execution")
    void shouldHandleBpmnErrorInAsyncExecution() {
      // given
      ExternalTaskException bpmnError = new ExternalTaskException("BUSINESS_ERROR", "Business validation failed");
      handler.setExecutionException(bpmnError);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      await().atMost(Duration.ofSeconds(10))
          .untilAsserted(() ->
              verify(externalTaskService).handleBpmnError(externalTask, "BUSINESS_ERROR", "Business validation failed", Map.of())
          );
    }

    @Test
    @DisplayName("Should handle technical failure in async execution")
    void shouldHandleTechnicalFailureInAsyncExecution() {
      // given
      RuntimeException technicalError = new RuntimeException("Database connection failed");
      handler.setExecutionException(technicalError);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      await().atMost(Duration.ofSeconds(10))
          .untilAsserted(() ->
              verify(externalTaskService).handleFailure(
                  externalTask,
                  "Technical error: RuntimeException",
                  "Database connection failed",
                  0,
                  0L
              )
          );
    }

    @Test
    @DisplayName("Should unlock task when thread pool rejects execution")
    void shouldUnlockTaskWhenThreadPoolRejectsExecution() {
      // given
      handler.shutdown(); // Shutdown to cause rejection

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      verify(externalTaskService).unlock(externalTask);
      verifyNoMoreInteractions(externalTaskService);
    }
  }

  @Nested
  @DisplayName("Queue Capacity Tests")
  class QueueCapacityTests {

    @Test
    @DisplayName("Should return correct remaining queue capacity")
    void shouldReturnCorrectRemainingQueueCapacity() {
      // given
      int expectedCapacity = taskExecutorProperties.getQueueCapacity();

      // when
      int remainingCapacity = handler.getQueueRemainingCapacity();

      // then
      assertEquals(expectedCapacity, remainingCapacity);
    }

    @Test
    @DisplayName("Should decrease queue capacity when tasks are submitted")
    void shouldDecreaseQueueCapacityWhenTasksAreSubmitted() {
      // given
      int initialCapacity = handler.getQueueRemainingCapacity();
      CountDownLatch taskStarted = new CountDownLatch(1);
      CountDownLatch taskCanFinish = new CountDownLatch(1);

      handler.setExecutionLatch(taskStarted, taskCanFinish);

      // when
      for (int i = 0; i < 6; i++) {
        handler.execute(externalTask, externalTaskService);
      }

      // Wait for a task to start
      await().atMost(Duration.ofSeconds(10))
          .until(() -> {
            try {
              return taskStarted.await(100, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
              return false;
            }
          });

      int capacityAfterSubmit = handler.getQueueRemainingCapacity();

      // then
      assertTrue(capacityAfterSubmit < initialCapacity);

      // Allow a task to finish
      taskCanFinish.countDown();

      // Wait for capacity to return
      await().atMost(Duration.ofSeconds(10))
          .until(() -> handler.getQueueRemainingCapacity() == initialCapacity);
    }
  }

  @Nested
  @DisplayName("Shutdown Tests")
  class ShutdownTests {

    @Test
    @DisplayName("Should shutdown executor service gracefully")
    void shouldShutdownExecutorServiceGracefully() {
      // given
      ThreadPoolExecutor executor = getExecutorService(handler);
      assertFalse(executor.isShutdown());

      // when
      handler.shutdown();

      // then
      assertTrue(executor.isShutdown());
    }

    @Test
    @DisplayName("Should complete running tasks during shutdown")
    void shouldCompleteRunningTasksDuringShutdown() {
      // given
      CountDownLatch taskStarted = new CountDownLatch(1);
      CountDownLatch taskCanFinish = new CountDownLatch(1);

      handler.setExecutionResult(Map.of("completed", true));
      handler.setExecutionLatch(taskStarted, taskCanFinish);

      // when
      handler.execute(externalTask, externalTaskService);

      // Wait for a task to start
      await().atMost(Duration.ofSeconds(10))
          .until(() -> {
            try {
              return taskStarted.await(100, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
              return false;
            }
          });

      handler.shutdown();
      taskCanFinish.countDown();

      // then
      await().atMost(Duration.ofSeconds(10))
          .untilAsserted(() ->
              verify(externalTaskService).complete(eq(externalTask), any(), any())
          );
    }
  }

  @Nested
  @DisplayName("Thread Pool Configuration Tests")
  class ThreadPoolConfigurationTests {

    @Test
    @DisplayName("Should respect core pool size configuration")
    void shouldRespectCorePoolSizeConfiguration() {
      // when
      ThreadPoolExecutor executor = getExecutorService(handler);

      // then
      assertEquals(taskExecutorProperties.getCorePoolSize(), executor.getCorePoolSize());
    }

    @Test
    @DisplayName("Should respect max pool size configuration")
    void shouldRespectMaxPoolSizeConfiguration() {
      // when
      ThreadPoolExecutor executor = getExecutorService(handler);

      // then
      assertEquals(taskExecutorProperties.getMaxPoolSize(), executor.getMaximumPoolSize());
    }

    @Test
    @DisplayName("Should use correct thread name prefix")
    void shouldUseCorrectThreadNamePrefix() {
      // given
      handler.setThreadNameCapture(true);

      // when
      handler.execute(externalTask, externalTaskService);

      // then
      await().atMost(Duration.ofSeconds(10))
          .until(() -> handler.getCapturedThreadName() != null);

      String capturedThreadName = handler.getCapturedThreadName();
      assertTrue(capturedThreadName.startsWith(taskExecutorProperties.getThreadNamePrefix()));
    }
  }

  private TaskExecutorProperties createDefaultTaskExecutorProperties() {
    TaskExecutorProperties properties = new TaskExecutorProperties();
    properties.setCorePoolSize(5);
    properties.setMaxPoolSize(10);
    properties.setQueueCapacity(25);
    properties.setThreadNamePrefix("task-exec-");
    properties.setKeepAliveSeconds(60);
    properties.setAllowCoreThreadTimeout(false);
    return properties;
  }

  // Testable implementation of AbstractAsyncExternalTaskHandler
  private static class TestableAsyncHandler extends AbstractAsyncExternalTaskHandler {
    // Getters and setters for test control
    @Setter
    private Map<String, Object> executionResult;
    @Setter
    private Exception executionException;
    @Getter
    private volatile boolean taskExecuted = false;
    private boolean captureThreadName = false;
    @Getter
    private volatile String capturedThreadName;
    private CountDownLatch taskStartedLatch;
    private CountDownLatch taskCanFinishLatch;

    public TestableAsyncHandler(ApplicationContextService applicationContextService,
                                @Nullable ObservationRegistry observationRegistry,
                                TaskExecutorProperties properties) {
      super(applicationContextService, observationRegistry, properties);
    }

    @Override
    protected Map<String, Object> executeExternalTask(@NotNull ExternalTask externalTask,
                                                      @NotNull ExternalTaskService externalTaskService)
        throws ExternalTaskException {
      if (captureThreadName) {
        capturedThreadName = Thread.currentThread().getName();
      }

      if (taskStartedLatch != null) {
        taskStartedLatch.countDown();
        try {
          taskCanFinishLatch.await();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }

      taskExecuted = true;

      if (executionException instanceof ExternalTaskException) {
        throw (ExternalTaskException) executionException;
      } else if (executionException instanceof RuntimeException) {
        throw (RuntimeException) executionException;
      } else if (executionException != null) {
        throw new RuntimeException(executionException);
      }

      return executionResult;
    }

    public void setThreadNameCapture(boolean capture) {
      this.captureThreadName = capture;
    }

    public void setExecutionLatch(CountDownLatch taskStarted, CountDownLatch taskCanFinish) {
      this.taskStartedLatch = taskStarted;
      this.taskCanFinishLatch = taskCanFinish;
    }
  }

  private ThreadPoolExecutor getExecutorService(TestableAsyncHandler handler) {
    return (ThreadPoolExecutor) ReflectionTestUtils.getField(handler, "executorService");
  }
}