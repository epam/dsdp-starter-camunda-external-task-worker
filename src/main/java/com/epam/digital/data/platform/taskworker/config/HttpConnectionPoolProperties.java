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

package com.epam.digital.data.platform.taskworker.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Optional HTTP connection pool settings for the BPMS external-task client.
 * Bound from {@code camunda.bpm.client.connection-pool}. All fields default to {@code null},
 * which preserves the builder's existing defaults.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "camunda.bpm.client.connection-pool")
public class HttpConnectionPoolProperties {

  /** Maximum total connections across all routes. When {@code null}, the builder default applies. */
  private Integer maxTotalConnections;

  /** Maximum connections per route (per BPMS host). When {@code null}, the builder default applies. */
  private Integer maxConnectionsPerRoute;

  /** Maximum time to wait for a free connection from the pool. When {@code null}, no timeout is applied. */
  private Duration connectionLeaseTimeout;
}
