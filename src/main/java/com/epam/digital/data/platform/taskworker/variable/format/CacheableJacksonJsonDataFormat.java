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

package com.epam.digital.data.platform.taskworker.variable.format;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.camunda.bpm.client.variable.impl.format.json.JacksonJsonDataFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

import java.util.Optional;

@Slf4j
@Component
public class CacheableJacksonJsonDataFormat extends JacksonJsonDataFormat {

  private static final String CACHE_NAME = "classForNameCache";

  private final CacheManager cacheManager;

  @Autowired
  public CacheableJacksonJsonDataFormat(ObjectMapper objectMapper, CacheManager cacheManager) {
    super("application/json", objectMapper);
    this.cacheManager = cacheManager;
    log.info("CacheableJacksonJsonDataFormat initialized as Spring component with cache manager");
  }

  @Override
  public <T> T readValue(String value, String typeIdentifier) {
    Optional<Class<?>> cls = loadClassWithCache(typeIdentifier);
    if (cls.isPresent()) {
      log.trace("Using cached class for: {}", typeIdentifier);
      return (T) readValue(value, cls.get());
    } else {
      log.debug("Using JavaType for: {}", typeIdentifier);
      JavaType javaType = constructJavaTypeFromCanonicalString(typeIdentifier);
      return readValue(value, javaType);
    }
  }

  /**
   * Loads a class using the cache to avoid repeated class loading
   */
  private Optional<Class<?>> loadClassWithCache(String className) {
    // Get the cache from the cache manager
    Cache cache = cacheManager.getCache(CACHE_NAME);
    if (cache == null) {
      log.debug("Cache '{}' not available, falling back to uncached operation", CACHE_NAME);
      return loadClass(className);
    }

    // Try to get from cache
    Cache.ValueWrapper cached = cache.get(className);
    if (cached != null) {
      return (Optional<Class<?>>) cached.get();
    }

    // Not in cache, load it
    log.debug("Cache miss for class: {}", className);
    Optional<Class<?>> cls = loadClass(className);
    cache.put(className, cls);
    return cls;
  }

  /**
   * Actually loads the class without caching
   */
  private Optional<Class<?>> loadClass(String className) {
    try {
      return Optional.of(Class.forName(className));
    } catch (ClassNotFoundException e) {
      log.debug("Class not found: {}", className, e);
      return Optional.empty();
    }
  }
}