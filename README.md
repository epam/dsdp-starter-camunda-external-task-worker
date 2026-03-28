# External Task Worker Spring Boot Starter

A comprehensive Spring Boot starter for building high-performance Camunda external task workers with built-in
observability, authentication, and asynchronous processing capabilities.

## Features

### 🔍 **Comprehensive Observability**

- **Distributed Tracing**: Full OpenTelemetry integration with B3 header propagation
- **Metrics Collection**: Micrometer-based metrics for task processing patterns
- **BPMN Correlation**: Automatic trace correlation between process engine and workers
- **Custom Span Exporter**: Enhanced Zipkin integration with BPMN-specific metadata

### ⚡ **High-Performance Async Processing**

- **Intelligent Task Fetching**: Capacity-aware task acquisition based on thread pool availability
- **Event-Driven Architecture**: Spring application events for task lifecycle management
- **Optimized Connection Pooling**: HTTP connections sized based on thread pool configuration
- **Backpressure Handling**: Graceful handling of thread pool saturation

### 🔐 **Enterprise Authentication**

- **Keycloak Integration**: Automatic system-user authentication for Camunda engine requests
- **Token Management**: Seamless access token handling with IdM service integration
- **Request Interception**: Transparent authentication header injection

### 🚀 **Developer Experience**

- **Zero Configuration**: Auto-configuration with sensible defaults
- **Variable Resolution**: Advanced variable lookup with expression evaluation
- **Error Handling**: Standardized BPMN error vs technical failure handling
- **Thread-Local Context**: Automatic task context management

## Quick Start

### 1. Add Dependency

**Maven:**

```xml

<dependency>
  <groupId>com.epam.digital.data.platform</groupId>
  <artifactId>camunda-external-task-worker-spring-starter</artifactId>
  <version>***</version>
</dependency>
```

**Gradle:**

```gradle
implementation 'com.epam.digital.data.platform:external-task-worker-spring-starter:***'
```

### 2. Configure Application Properties

```yaml
# External Task Client Configuration
camunda.bpm.client:
  base-url: http://camunda-engine:8080/engine-rest
  worker-id: my-worker
  max-tasks: 10
  lock-duration: 10000

# Thread Pool Configuration
concurrency-config:
  core-pool-size: 5
  max-pool-size: 10
  queue-capacity: 25
  thread-name-prefix: "task-exec-"

# Authentication (Optional)
keycloak:
  url: https://keycloak.example.com
  system-user:
    realm: camunda-realm
    client-id: camunda-client
    client-secret: your-secret

# Observability
management:
  zipkin:
    tracing:
      endpoint: http://zipkin:9411
```

### 3. Create Your First Handler

#### Synchronous Handler

```java

@Component
@ExternalTaskSubscription("process-document")
public class DocumentProcessorHandler extends AbstractExternalTaskHandler {

  @Override
  protected Map<String, Object> executeExternalTask(
      ExternalTask externalTask,
      ExternalTaskService externalTaskService) throws ExternalTaskException {

    // Resolve variables with automatic type conversion
    String documentId = resolveRequiredVariable(externalTask, "documentId");
    Optional<String> comment = resolveVariable(externalTask, "comment");

    // Your business logic here
    processDocument(documentId, comment.orElse(""));

    // Return variables to set in process instance
    return Map.of(
        "processed", true,
        "timestamp", Instant.now()
    );
  }

  private void processDocument(String documentId, String comment) {
    // Implementation here
  }
}
```

#### Asynchronous Handler

```java

@Component
@ExternalTaskSubscription("heavy-computation")
public class HeavyComputationHandler extends AbstractAsyncExternalTaskHandler {

  public HeavyComputationHandler(
      ApplicationContextService applicationContextService,
      ObservationRegistry observationRegistry,
      TaskExecutorProperties properties) {
    super(applicationContextService, observationRegistry, properties);
  }

  @Override
  protected Map<String, Object> executeExternalTask(
      ExternalTask externalTask,
      ExternalTaskService externalTaskService) throws ExternalTaskException {

    // This will be executed asynchronously in a separate thread
    String data = resolveRequiredVariable(externalTask, "data");
    String result = performHeavyComputation(data);

    return Map.of("result", result);
  }
}
```

## Advanced Features

### Variable Resolution with Expressions

The starter supports dynamic variable resolution using expressions:

```java
// If task variable "targetField" contains "{{- userData -}}"
// This will resolve to the value of "userData" from external context
String dynamicValue = resolveVariable(externalTask, "targetField")
        .orElse("defaultValue");
```

### BPMN Error Handling

```java

@Override
protected Map<String, Object> executeExternalTask(
    ExternalTask externalTask,
    ExternalTaskService externalTaskService) throws ExternalTaskException {

  if (!isValidInput(input)) {
    // This will be caught by BPMN error boundary events
    throw new ExternalTaskException("VALIDATION_FAILED",
        "Input validation failed for field: " + fieldName);
  }

  return processValidInput(input);
}
```

### Event-Driven Processing

Listen to task completion events for monitoring or cleanup:

```java

@Component
public class TaskEventListener {

  @EventListener
  public void handleTaskCompletion(AsyncExternalTaskCompletionEvent event) {
    AsyncEngineClient client = (AsyncEngineClient) event.getSource();
    log.info("Task completed by worker: {}", client.getWorkerId());

    // Update metrics, trigger cleanup, etc.
  }
}
```

## Configuration Reference

### Thread Pool Configuration

```yaml
concurrency-config:
  core-pool-size: 5                      # Core threads (default: 5)
  max-pool-size: 10                      # Max threads (default: 10)
  queue-capacity: 25                     # Queue size (default: 25)
  thread-name-prefix: "task-exec-"       # Thread naming (default: "task-exec-")
  allow-core-thread-timeout: false       # Core thread timeout (default: false)
  keep-alive-seconds: 60                 # Thread keep-alive (default: 60)
```

### Authentication Configuration

```yaml
keycloak:
  url: https://your-keycloak-server.com
  system-user:
    realm: your-realm
    client-id: your-client-id
    client-secret: your-client-secret
```

### External Task Client Configuration

```yaml
camunda.bpm.client:
  base-url: http://camunda-engine:8080/engine-rest
  worker-id: ${spring.application.name}-worker
  max-tasks: 10
  lock-duration: 10000
  async-response-timeout: 5000
  use-priority: true
  disable-auto-fetching: false
  disable-backoff-strategy: false
```

## Observability

### Distributed Tracing

The starter automatically instruments all external task operations with OpenTelemetry:

- **Task Execution**: `camunda.external.task.handler.execute`
- **Task Completion**: `camunda.external.task.worker.complete.task`
- **Failure Handling**: `camunda.external.task.worker.handle.failure`
- **BPMN Errors**: `camunda.external.task.worker.handle.bpmn.error`
- **HTTP Requests**: `camunda.engine.http.request`

### Metrics

Automatic metrics collection includes:

- Task fetching counts by topic: `camunda.external.task.worker.fetched.tasks`
- Processing duration and success rates
- Thread pool utilization metrics

### Custom Span Attributes

Tasks automatically include trace correlation with:

- Process instance ID
- Process definition key
- Task topic and worker ID
- BPMN trace correlation (when available)

## Architecture

### Component Overview

```
External Task Worker Starter
├── Core Handler Framework
│   ├── AbstractExternalTaskHandler      # Base synchronous handler
│   └── AbstractAsyncExternalTaskHandler # Base asynchronous handler
├── Observability Infrastructure
│   ├── TracingTopicSubscriptionManager  # Instrumented task fetching
│   ├── TracingRequestExecutor          # HTTP request tracing
│   ├── TracingExternalTaskService      # Task operation tracing
│   └── BpmnTracingSpanExporter         # BPMN-aware span export
├── Async Processing
│   ├── AsyncEngineClient               # Event-driven engine client  
│   ├── AsyncTopicSubscriptionManager   # Capacity-aware task fetching
│   └── AsyncExternalTaskClientBuilder  # Optimized client builder
└── Authentication
    ├── KeycloakAuthProvider            # Token-based authentication
    └── DdmPropertiesAwareClientFactory # Auth-enabled client factory
```

### Processing Flow

1. **Task Fetching**: Capacity-aware fetching based on thread pool availability
2. **Authentication**: Automatic Keycloak token injection for engine requests
3. **Tracing Setup**: Distributed trace context establishment
4. **Task Execution**: Business logic execution with error handling
5. **Result Processing**: Task completion or error reporting
6. **Event Publishing**: Completion events for monitoring and cleanup
7. **Context Cleanup**: Thread-local context cleanup

## Best Practices

### Handler Implementation

```java

@Component
@ExternalTaskSubscription("my-topic")
public class MyTaskHandler extends AbstractExternalTaskHandler {

  @Override
  protected Map<String, Object> executeExternalTask(
      ExternalTask externalTask,
      ExternalTaskService externalTaskService) throws ExternalTaskException {

    try {
      // 1. Resolve required variables early
      String requiredParam = resolveRequiredVariable(externalTask, "param");

      // 2. Use Optional for optional variables
      Optional<String> optionalParam = resolveVariable(externalTask, "optional");

      // 3. Perform business logic
      BusinessResult result = businessService.process(requiredParam, optionalParam);

      // 4. Return only necessary variables
      return Map.of(
          "resultId", result.getId(),
          "status", result.getStatus()
      );

    } catch (BusinessValidationException e) {
      // Convert business exceptions to BPMN errors
      throw new ExternalTaskException("BUSINESS_VALIDATION_ERROR", e.getMessage(), e);
    }
    // Technical exceptions are automatically handled as failures with retries
  }
}
```

### Async Handler Guidelines

- Use async handlers for CPU-intensive or long-running operations
- Configure thread pool size based on your system's capacity
- Monitor queue capacity to prevent saturation
- Consider using separate handlers for different processing patterns

### Error Handling Strategy

- **BPMN Errors**: Use `ExternalTaskException` for business conditions that should be handled by the process
- **Technical Failures**: Let runtime exceptions bubble up for automatic retry handling
- **Validation**: Fail fast with clear error messages and appropriate error codes

## Troubleshooting

### Common Issues

**1. Tasks not being fetched**

- Check thread pool configuration
- Verify queue capacity is not zero
- Check authentication configuration

**2. Authentication failures**

- Verify Keycloak configuration
- Check system user credentials
- Ensure IdM service connectivity

**3. High memory usage**

- Review thread pool sizing
- Check for thread-local context leaks
- Monitor connection pool usage

**4. Missing traces**

- Verify Zipkin endpoint configuration
- Check observation registry bean creation
- Ensure tracing dependencies are present

### Debugging

Enable debug logging:

```yaml
logging.level:
  com.epam.digital.data.platform.taskworker: DEBUG
  org.camunda.bpm.client: DEBUG
```

Monitor thread pool health:

```java

@Component
public class ThreadPoolMonitor {

  @EventListener
  public void handleTaskCompletion(AsyncExternalTaskCompletionEvent event) {
    // Access async handler to check queue status
    // Log queue remaining capacity, active threads, etc.
  }
}
```

## Contributing

1. Fork the repository
2. Create a feature branch
3. Add tests for new functionality
4. Ensure all tests pass
5. Submit a pull request

## License

Copyright 2025 EPAM Systems.

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    https://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
