# AGENTS.md

This file provides guidance to agentic coding assistants working in this repository.

> Global code style, Javadoc rules, environment-config policy, Git conventions, and prohibited
> operations live in the user-level CLAUDE.md (`~/.claude/CLAUDE.md`). This file covers only what
> is specific to this library.

## What this project is

Spring Boot 4.1.x **starter** (library, not an application) that provides infrastructure for building
Camunda 7.24 external task workers. Consumers depend on the artifact
`com.epam.digital.data.platform:camunda-external-task-worker-starter` and extend the abstract
handler classes; everything else (client wiring, Keycloak auth, OTel tracing, async thread pool,
variable resolution) is auto-configured.

There are no Maven submodules — single-module project, Java 21.

## Build & Test Commands

```shell
mvn verify                                      # full build: unit + IT + checkstyle + coverage
mvn package -DskipTests                         # build without tests
mvn test                                        # unit tests only
mvn failsafe:integration-test                   # IT only
mvn test -Dtest=YourTestClass                   # single unit test class
mvn test -Dtest=YourTestClass#methodName        # single unit test method
mvn failsafe:integration-test -Dit.test=YourIT  # single IT class
```

## Code Style

### General
- Java 21, Spring Boot 4.1.x; follow Google Java Style Guide
- **2-space indentation**, max **120-character line length**, UTF-8 encoding
- Prefer constructor injection — never `@Autowired` on fields
- Use `var` for local variables where the type is obvious from context

### Imports — CRITICAL
- **NEVER** use fully qualified class names inline (e.g., `java.util.List`, `java.util.Map`)
- Always add an `import` statement and use the short name: `List`, `Map`, `Optional`
- Organize imports: static imports last, no wildcard imports

### Lombok
Use Lombok to reduce boilerplate; observed patterns in this codebase:
- `@Slf4j` — on every class that logs
- `@RequiredArgsConstructor` — on `@Component`/`@Configuration` classes with `final` fields
- `@Getter` / `@Setter` — on `@ConfigurationProperties` beans
- `@Builder` — on immutable data holders (e.g., `BpmnSpanData`)
- Do **not** mix `@RequiredArgsConstructor` with a manually written constructor

### Naming Conventions
- Classes: `PascalCase`
- Methods and variables: `camelCase`
- Constants: `UPPER_SNAKE_CASE`
- Packages: `lowercase`
- Unit test classes: `*Test.java`; integration test classes: `*IT.java`

### Javadoc — CRITICAL
- **Always** use `/** */` Javadoc for: classes/interfaces (purpose, responsibilities), public and
  package-private methods (`@param`, `@return`, `@throws`), and non-obvious fields
- **Never** use `//` comments to describe what a class or method does — only for short inline
  clarifications inside method bodies (e.g., explaining a tricky expression)
- Use `{@link}`, `{@code}`, `<p>`, `<pre>`, `<ul>/<li>` tags for structure in complex Javadocs

### Environment-Specific Values — CRITICAL
- **Never** hardcode environment-specific defaults (URLs, bucket names, credentials) in Java code
  or Spring `application.yaml` placeholders
- Use `${ENV_VAR}` (no `:default`), not `${ENV_VAR:some-default}`
- `@ConfigurationProperties` fields must be `null` by default — let Spring fail fast if missing
- **Exception:** `application-local.yaml`, `application-test.yaml`, and IT test profiles under
  `src/it/resources` may use localhost defaults
- `TaskExecutorProperties` thread-pool defaults (5/10/25/60) are acceptable — they are purely
  operational tuning, not environment-specific values

### Spring Annotations
- Use `@ConditionalOnProperty`, `@ConditionalOnBean`, `@ConditionalOnMissingBean` to guard beans
- Register auto-configurations via
  `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`
- Beans are discovered by `@ComponentScan` rooted at the `taskworker` package — **do not move
  classes outside this subtree** without updating the scan

## Error Handling Contract

This is the **public API for consumer subclasses** — preserve it:

| Exception | Outcome |
|---|---|
| `ExternalTaskException` | BPMN error reported to engine |
| `RetryableRuntimeException` | Technical failure with retry count and delay |
| Any other `RuntimeException` | Technical failure with 0 retries |

- Subclasses must throw `ExternalTaskException` for business/BPMN errors
- Do **not** catch `ExternalTaskException` in subclasses unless intentionally swallowing the error
- Let other runtime exceptions bubble; the abstract handler wraps them into failures with retries

## Architecture

### Auto-configuration entry point

`ExternalTaskHandlerAutoConfiguration` is registered via
`src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
It is a bare `@AutoConfiguration` with `@ComponentScan` + `@EnableConfigurationProperties(TaskExecutorProperties.class)`
— it creates no beans directly; it just enables component scanning over the `taskworker` package.

### Package layout under `com.epam.digital.data.platform.taskworker`

- `handler/` — `AbstractExternalTaskHandler`: synchronous Template-Method base class. Subclasses
  override `executeExternalTask(...)`. Handles variable resolution (incl. `{{- name -}}` indirection
  resolved against `ApplicationContextService`), Micrometer observations, BPMN trace correlation,
  `ExternalTaskHolder` thread-local lifecycle, and the error split described above.
- `async/` — `AbstractAsyncExternalTaskHandler` extends the sync one and dispatches to a
  `ThreadPoolTaskExecutor`. On rejection it **unlocks** the task so another worker can pick it up.
  `AsyncEngineClient` + `AsyncTopicSubscriptionManager` make fetching capacity-aware.
  `AsyncExternalTaskCompletionEvent` is published on completion for downstream listeners.
- `tracing/client/` — OTel-instrumented decorators for the Camunda client. Span names follow the
  pattern `camunda.external.task.*` and `camunda.engine.http.request`.
- `telemetry/` — `BpmnTracingSpanExporter` decorates the Zipkin exporter to attach BPMN metadata
  (`BpmnSpanData`) so engine and worker traces correlate.
- `auth/` — `KeycloakAuthProvider` + `DdmPropertiesAwareClientFactory` inject a system-user bearer
  token (via `ddm-idm-client`) into every engine HTTP request. Activated by `keycloak.*` props.
- `variable/format/CacheableJacksonJsonDataFormat` — Spin/Jackson data format that caches resolved
  classes via the `classForNameCache` Caffeine cache.
- `config/` — `TaskExecutorProperties` (`concurrency-config.*`), `ExternalApplicationContextConfig`
  (gated on `storage.application-context.type=external`), `RedisApplicationContextConfig`,
  `GeneralStorageConfig`.
- `context/ExternalTaskHolder` — thread-local current-task holder used in cross-cutting code.
- `exception/` — `ExternalTaskException`, `RetryableRuntimeException`. Public error contract.

### Request flow (engine → handler)

1. `TracingTopicSubscriptionManager` / `AsyncTopicSubscriptionManager` poll for tasks, sized by
   free thread-pool capacity in the async case.
2. `TracingRequestExecutor` attaches the Keycloak bearer token and OTel trace headers.
3. Task lands in `AbstractExternalTaskHandler.execute(...)`: observation is started, task is stored
   in `ExternalTaskHolder`, then subclass `executeExternalTask` is called.
4. Returned `Map<String,Object>` is completed via `TracingExternalTaskService`; errors are handled
   per the error contract above.
5. `AsyncExternalTaskCompletionEvent` is published; thread-local context is cleared.

### Configuration prefixes

- `camunda.bpm.client.*` — Camunda's own client properties
- `concurrency-config.*` → `TaskExecutorProperties` (core/max pool, queue capacity, keep-alive)
- `keycloak.url` and `keycloak.system-user.{realm,client-id,client-secret}`
- `storage.application-context.type` (`external`) — selects `ApplicationContextService`
- `management.zipkin.tracing.endpoint` — Zipkin span export

## Testing Conventions

- **Unit tests** — `src/test/java/`, named `*Test.java`, JUnit 5 + Mockito, **no Spring context**.
  - `@ExtendWith(MockitoExtension.class)`, `@DisplayName` on class and every `@Test` method
  - Group related tests in `@Nested` inner classes
  - Use `Awaitility` for async assertions (`await().atMost(...).untilAsserted(...)`)
  - Create inner `static` testable subclasses of abstract handlers to exercise them
- **Integration tests** — `src/it/java/`, named `*IT.java`, run by Failsafe.
  - `@SpringBootTest` with explicit class list; `@ActiveProfiles` to select YAML profile
  - `WireMock` mocks both the Camunda engine and external context service — no real engine needed
  - Use Scenario-based WireMock stubs (first call returns a task, second returns empty) to test
    exactly one task execution; assert with `Awaitility` at most 2 seconds
  - Base classes: `BaseIT` (common wiring), `ExternalContextBaseIT` (adds Feign/external context)
- **Sonar coverage exclusions** (already in `pom.xml`): `**Config.java`, `**Exception.java`,
  `BpmnSpanData.java`. Do not add coverage for these.

## Things to know before changing code

- **Auto-config contract:** beans are discovered by `@ComponentScan` rooted at `taskworker` —
  moving a class outside that subtree silently disables it.
- **Async subclass constructors** must call the 3-arg super:
  `(ApplicationContextService, ObservationRegistry, TaskExecutorProperties)`.
- **Variable indirection:** task variable values matching `{{- name -}}` are resolved against
  `ApplicationContextService`, not used as literals. Preserve this when adding variable helpers.
- **This is a library** — no `@SpringBootApplication`, no `main` method, no hardcoded defaults.
  Consumer applications provide all environment-specific configuration.
- **Git commits:** format `[TICKET-ID] Short description` (imperative mood, ≤ 72 chars first line).
  Always run `mvn verify` before committing.
