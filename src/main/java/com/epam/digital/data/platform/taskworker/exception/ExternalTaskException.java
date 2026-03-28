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

package com.epam.digital.data.platform.taskworker.exception;

import lombok.Getter;

import java.util.Map;

/**
 * Exception for business errors in external task processing that should be handled
 * as BPMN errors in the process definition.
 *
 * <p>When thrown from external task handlers, this exception is converted to a BPMN error
 * that can be caught by error boundary events in the process model. The error code
 * corresponds to the BPMN error definition that should handle this condition.
 *
 * <p>Use this for expected business conditions like validation failures or business
 * rule violations. Technical errors should use regular runtime exceptions.
 */
@Getter
public class ExternalTaskException extends Exception {

  /**
   * The business error code that identifies the specific error type.
   * This code is used to match BPMN error boundary events in the process definition.
   */
  private final String code;

  /**
   * Additional variables to be set in the process instance when the error occurs.
   * These variables can be used by the process to handle the error condition appropriately.
   */
  private transient final Map<String, Object> variables;

  /**
   * Creates a new external task exception with error code and message.
   *
   * @param code    the business error code for BPMN error matching
   * @param message the error message describing the condition
   */
  public ExternalTaskException(String code, String message) {
    this(code, message, Map.of());
  }

  /**
   * Creates a new external task exception with error code, message, and variables.
   *
   * @param code      the business error code for BPMN error matching
   * @param message   the error message describing the condition
   * @param variables additional variables to set in the process instance when the error occurs;
   *                  a defensive copy will be made to ensure immutability
   */
  public ExternalTaskException(String code, String message, Map<String, Object> variables) {
    super(message);
    this.code = code;
    this.variables = Map.copyOf(variables);
  }

  /**
   * Creates a new external task exception with error code, message, and underlying cause.
   *
   * @param code    the business error code for BPMN error matching
   * @param message the error message describing the condition
   * @param cause   the underlying exception that triggered this business error
   */
  public ExternalTaskException(String code, String message, Throwable cause) {
    this(code, message, Map.of(), cause);
  }

  /**
   * Creates a new external task exception with error code, message, variables, and underlying cause.
   *
   * @param code      the business error code for BPMN error matching
   * @param message   the error message describing the condition
   * @param variables additional variables to set in the process instance when the error occurs;
   *                  a defensive copy will be made to ensure immutability
   * @param cause     the underlying exception that triggered this business error
   */
  public ExternalTaskException(String code, String message, Map<String, Object> variables, Throwable cause) {
    super(message, cause);
    this.code = code;
    this.variables = Map.copyOf(variables);
  }
}
