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

/**
 * Exception for retryable failures in external task processing.
 *
 * <p>When thrown from external task handlers, this exception is converted to a failure
 * that means that this external task is going to be executed once more if retry count is not 0.
 *
 * <p>Use this for retryable exceptions like timeout or service unavailable.
 * Technical errors should use regular runtime exceptions with 0 retries.
 */
@Getter
public class RetryableRuntimeException extends RuntimeException {

  public static final Integer DEFAULT_RETRY_COUNT = 1;

  private final int retryCount;
  private final long retryDelayInMillis;

  /**
   * Constructs a new RetryableRuntimeException with a default retry count and the specified delay and detail message.
   * Uses {@link #DEFAULT_RETRY_COUNT} for the number of retry attempts.
   *
   * @param retryDelay the delay in milliseconds before the next retry attempt
   * @param message    the detail message explaining the reason for the exception
   */
  public RetryableRuntimeException(long retryDelay, String message) {
    this(DEFAULT_RETRY_COUNT, retryDelay, message);
  }

  /**
   * Constructs a new RetryableRuntimeException with a default retry count and the specified delay, detail message,
   * and cause.
   * Uses {@link #DEFAULT_RETRY_COUNT} for the number of retry attempts.
   *
   * @param retryDelay the delay in milliseconds before the next retry attempt
   * @param message    the detail message explaining the reason for the exception
   * @param cause      the cause of this exception (which is saved for later retrieval by the
   *                   {@link #getCause()} method)
   */
  public RetryableRuntimeException(long retryDelay, String message, Throwable cause) {
    this(DEFAULT_RETRY_COUNT, retryDelay, message, cause);
  }

  /**
   * Constructs a new RetryableRuntimeException with the specified retry parameters and detail message.
   *
   * @param retryCount the number of retry attempts remaining for this exception
   * @param retryDelay the delay in milliseconds before the next retry attempt
   * @param message    the detail message explaining the reason for the exception
   */
  public RetryableRuntimeException(int retryCount, long retryDelay, String message) {
    super(message);
    this.retryCount = retryCount;
    this.retryDelayInMillis = retryDelay;
  }

  /**
   * Constructs a new RetryableRuntimeException with the specified retry parameters, detail message, and cause.
   *
   * @param retryCount         the number of retry attempts remaining for this exception
   * @param retryDelayInMillis the delay in milliseconds before the next retry attempt
   * @param message            the detail message explaining the reason for the exception
   * @param cause              the cause of this exception (which is saved for later retrieval by the
   *                           {@link #getCause()} method)
   */
  public RetryableRuntimeException(int retryCount, long retryDelayInMillis, String message, Throwable cause) {
    super(message, cause);
    this.retryCount = retryCount;
    this.retryDelayInMillis = retryDelayInMillis;
  }
}
