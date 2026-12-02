package com.epam.digital.data.platform.taskworker.variable.format;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CacheableJacksonJsonDataFormat Tests")
class CacheableJacksonJsonDataFormatTest {

  @Mock
  private ObjectMapper objectMapper;

  @Mock
  private CacheManager cacheManager;

  @Mock
  private Cache cache;

  @Mock
  private Cache.ValueWrapper valueWrapper;

  @Mock
  private JavaType javaType;

  private CacheableJacksonJsonDataFormat dataFormat;

  @BeforeEach
  void setUp() {
    dataFormat = new CacheableJacksonJsonDataFormat(objectMapper, cacheManager);
  }

  @Test
  @DisplayName("Should use cached class when available")
  void shouldUseCachedClassWhenAvailable() {
    // given
    String jsonValue = "{\"name\":\"test\"}";
    String typeIdentifier = "java.lang.String";
    String expectedResult = "test";
    Optional<Class<?>> cachedClass = Optional.of(String.class);

    when(cacheManager.getCache("classForNameCache")).thenReturn(cache);
    when(cache.get(typeIdentifier)).thenReturn(valueWrapper);
    when(valueWrapper.get()).thenReturn(cachedClass);

    // Create spy to mock the readValue(String, Class) method
    CacheableJacksonJsonDataFormat spyFormat = spy(dataFormat);
    doReturn(expectedResult).when(spyFormat).readValue(jsonValue, String.class);

    // when
    String result = spyFormat.readValue(jsonValue, typeIdentifier);

    // then
    assertEquals(expectedResult, result);
    verify(cache).get(typeIdentifier);
    verify(spyFormat).readValue(jsonValue, String.class);
  }

  @Test
  @DisplayName("Should load class and cache it when not in cache")
  void shouldLoadClassAndCacheItWhenNotInCache() {
    // given
    String jsonValue = "{\"name\":\"test\"}";
    String typeIdentifier = "java.lang.String";
    String expectedResult = "test";

    when(cacheManager.getCache("classForNameCache")).thenReturn(cache);
    when(cache.get(typeIdentifier)).thenReturn(null); // Cache miss

    CacheableJacksonJsonDataFormat spyFormat = spy(dataFormat);
    doReturn(expectedResult).when(spyFormat).readValue(jsonValue, String.class);

    // when
    String result = spyFormat.readValue(jsonValue, typeIdentifier);

    // then
    assertEquals(expectedResult, result);
    verify(cache).get(typeIdentifier);
    verify(cache).put(eq(typeIdentifier), any(Optional.class));
  }

  @Test
  @DisplayName("Should use JavaType when class not found")
  void shouldUseJavaTypeWhenClassNotFound() throws Exception {
    // given
    String jsonValue = "{\"custom\":\"object\"}";
    String typeIdentifier = "com.non.existent.Class";
    String expectedResult = "result";

    when(cacheManager.getCache("classForNameCache")).thenReturn(cache);
    when(cache.get(typeIdentifier)).thenReturn(null);

    CacheableJacksonJsonDataFormat spyFormat = spy(dataFormat);
    doReturn(javaType).when(spyFormat).constructJavaTypeFromCanonicalString(typeIdentifier);
    doReturn(expectedResult).when(objectMapper).readValue(jsonValue, javaType);

    // when
    String result = spyFormat.readValue(jsonValue, typeIdentifier);

    // then
    assertEquals(expectedResult, result);
    verify(spyFormat).constructJavaTypeFromCanonicalString(typeIdentifier);
    verify(objectMapper).readValue(jsonValue, javaType);
    verify(cache).put(typeIdentifier, Optional.empty());
  }

  @Test
  @DisplayName("Should fallback to uncached operation when cache not available")
  void shouldFallbackToUncachedOperationWhenCacheNotAvailable() {
    // given
    String jsonValue = "{\"name\":\"test\"}";
    String typeIdentifier = "java.lang.String";
    String expectedResult = "test";

    when(cacheManager.getCache("classForNameCache")).thenReturn(null); // No cache available

    CacheableJacksonJsonDataFormat spyFormat = spy(dataFormat);
    doReturn(expectedResult).when(spyFormat).readValue(jsonValue, String.class);

    // when
    String result = spyFormat.readValue(jsonValue, typeIdentifier);

    // then
    assertEquals(expectedResult, result);
    verify(cacheManager).getCache("classForNameCache");
  }

  @Test
  @DisplayName("Should handle cached empty optional for non-existent class")
  void shouldHandleCachedEmptyOptionalForNonExistentClass() throws Exception {
    // given
    String jsonValue = "{\"custom\":\"object\"}";
    String typeIdentifier = "com.cached.nonexistent.Class";
    String expectedResult = "result";
    Optional<Class<?>> cachedEmptyOptional = Optional.empty();

    when(cacheManager.getCache("classForNameCache")).thenReturn(cache);
    when(cache.get(typeIdentifier)).thenReturn(valueWrapper);
    when(valueWrapper.get()).thenReturn(cachedEmptyOptional);

    CacheableJacksonJsonDataFormat spyFormat = spy(dataFormat);
    doReturn(javaType).when(spyFormat).constructJavaTypeFromCanonicalString(typeIdentifier);
    when(objectMapper.readValue(jsonValue, javaType)).thenReturn(expectedResult);

    // when
    String result = spyFormat.readValue(jsonValue, typeIdentifier);

    // then
    assertEquals(expectedResult, result);
    verify(cache).get(typeIdentifier);
    verify(spyFormat).constructJavaTypeFromCanonicalString(typeIdentifier);
    verify(objectMapper).readValue(jsonValue, javaType);
  }
}