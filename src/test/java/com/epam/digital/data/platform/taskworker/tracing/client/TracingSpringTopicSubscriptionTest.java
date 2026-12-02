package com.epam.digital.data.platform.taskworker.tracing.client;

import org.camunda.bpm.client.spring.boot.starter.ClientProperties;
import org.camunda.bpm.client.spring.impl.subscription.SubscriptionConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TracingSpringTopicSubscription Tests")
class TracingSpringTopicSubscriptionTest {

  private TracingSpringTopicSubscription tracingSubscription;
  private SubscriptionConfiguration subscriptionConfiguration;

  @BeforeEach
  void setUp() {
    tracingSubscription = new TracingSpringTopicSubscription();
    subscriptionConfiguration = mock(SubscriptionConfiguration.class);

    // Inject the mock configuration using reflection
    ReflectionTestUtils.setField(tracingSubscription, "subscriptionConfiguration", subscriptionConfiguration);
    ReflectionTestUtils.setField(tracingSubscription, "clientProperties", mock(ClientProperties.class));
  }

  @Test
  @DisplayName("Should add tracing variables when variable names exist")
  void shouldAddTracingVariablesWhenVariableNamesExist() throws Exception {
    // given
    List<String> existingVariables = new ArrayList<>();
    existingVariables.add("businessVariable1");
    existingVariables.add("businessVariable2");

    when(subscriptionConfiguration.getVariableNames()).thenReturn(existingVariables);

    // when
    tracingSubscription.afterPropertiesSet();

    // then
    verify(subscriptionConfiguration, times(2)).getVariableNames(); // Called twice in implementation

    // Verify the enhanced list was set
    verify(subscriptionConfiguration).setVariableNames(argThat(variables ->
        variables.size() == 4 &&
            variables.contains("businessVariable1") &&
            variables.contains("businessVariable2") &&
            variables.contains("X-TRACING-TRACE-ID") &&
            variables.contains("X-TRACING-SPAN-ID")
    ));
  }

  @Test
  @DisplayName("Should preserve existing variables when adding tracing variables")
  void shouldPreserveExistingVariablesWhenAddingTracingVariables() throws Exception {
    // given
    List<String> existingVariables = new ArrayList<>();
    existingVariables.add("customVar1");
    existingVariables.add("customVar2");
    existingVariables.add("customVar3");

    when(subscriptionConfiguration.getVariableNames()).thenReturn(existingVariables);

    // when
    tracingSubscription.afterPropertiesSet();

    // then
    verify(subscriptionConfiguration).setVariableNames(argThat(variables -> {
      // Should have original 3 + 2 tracing variables = 5 total
      if (variables.size() != 5) return false;

      // Check all original variables are preserved
      return variables.contains("customVar1") &&
          variables.contains("customVar2") &&
          variables.contains("customVar3") &&
          variables.contains("X-TRACING-TRACE-ID") &&
          variables.contains("X-TRACING-SPAN-ID");
    }));
  }

  @Test
  @DisplayName("Should not modify configuration when variable names is null")
  void shouldNotModifyConfigurationWhenVariableNamesIsNull() throws Exception {
    // given
    when(subscriptionConfiguration.getVariableNames()).thenReturn(null);

    // when
tracingSubscription.afterPropertiesSet();

    // then
    verify(subscriptionConfiguration, times(1)).getVariableNames(); // Called once to check if null
    verify(subscriptionConfiguration, never()).setVariableNames(any()); // Should not be called
  }

  @Test
  @DisplayName("Should handle empty variable names list")
  void shouldHandleEmptyVariableNamesList() throws Exception {
    // given
    List<String> emptyVariables = new ArrayList<>();
    when(subscriptionConfiguration.getVariableNames()).thenReturn(emptyVariables);

    // when
    tracingSubscription.afterPropertiesSet();

    // then
    verify(subscriptionConfiguration).setVariableNames(argThat(variables ->
        variables.size() == 2 &&
            variables.contains("X-TRACING-TRACE-ID") &&
            variables.contains("X-TRACING-SPAN-ID")
    ));
  }

  @Test
  @DisplayName("Should create new mutable list from existing variables")
  void shouldCreateNewMutableListFromExistingVariables() {
    // given
    // Use an immutable list to ensure a new mutable list is created
    List<String> immutableVariables = List.of("var1", "var2");
    when(subscriptionConfiguration.getVariableNames()).thenReturn(immutableVariables);

    // when & then - should not throw exception despite an immutable source list
    assertDoesNotThrow(() -> tracingSubscription.afterPropertiesSet());

    verify(subscriptionConfiguration).setVariableNames(argThat(variables -> {
      // Verify a new list was created and is mutable
      return variables instanceof ArrayList &&
          variables.size() == 4 &&
          variables.contains("var1") &&
          variables.contains("var2") &&
          variables.contains("X-TRACING-TRACE-ID") &&
          variables.contains("X-TRACING-SPAN-ID");
    }));
  }

  @Test
  @DisplayName("Should handle duplicate tracing variables gracefully")
  void shouldHandleDuplicateTracingVariablesGracefully() throws Exception {
    // given
    List<String> existingVariables = new ArrayList<>();
    existingVariables.add("businessVar");
    existingVariables.add("X-TRACING-TRACE-ID"); // Already exists

    when(subscriptionConfiguration.getVariableNames()).thenReturn(existingVariables);

    // when
    tracingSubscription.afterPropertiesSet();

    // then
    verify(subscriptionConfiguration).setVariableNames(argThat(variables ->
        variables.size() == 4 && // businessVar + X-TRACING-TRACE-ID (existing) + X-TRACING-TRACE-ID (added) + X-TRACING-SPAN-ID
            variables.contains("businessVar") &&
            variables.contains("X-TRACING-TRACE-ID") &&
            variables.contains("X-TRACING-SPAN-ID")
    ));
  }
}