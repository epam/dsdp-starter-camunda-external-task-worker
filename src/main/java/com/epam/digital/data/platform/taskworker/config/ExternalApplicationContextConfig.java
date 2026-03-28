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

package com.epam.digital.data.platform.taskworker.config;

import com.epam.digital.data.platform.integration.idm.service.IdmService;
import com.epam.digital.data.platform.storage.form.factory.StorageServiceFactory;
import com.epam.digital.data.platform.storage.form.service.ApplicationContextService;
import com.epam.digital.data.platform.storage.form.service.ExternalContextService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "storage.application-context", name = "type", havingValue = "external")
@EnableFeignClients(clients = {
    ExternalContextService.class
})
public class ExternalApplicationContextConfig {

  @Bean
  public ApplicationContextService mongoApplicationContextService(@Qualifier("storageServiceFactory") StorageServiceFactory factory,
                                                                  ExternalContextService service,
                                                                  IdmService idmService) {
    return factory.applicationExternalContextService(service, idmService);
  }
}
