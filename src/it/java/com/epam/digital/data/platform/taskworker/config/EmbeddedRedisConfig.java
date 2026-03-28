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

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import redis.clients.jedis.HostAndPort;
import redis.embedded.RedisCluster;

import java.io.IOException;
import java.util.List;

@TestConfiguration
@Profile("redis")
public class EmbeddedRedisConfig {

  private RedisCluster redisCluster;

  @Value("${storage.backend.redis.sentinel.master}")
  private String master;
  @Value("${storage.backend.redis.sentinel.nodes}")
  private String nodes;

  @PostConstruct
  public void postConstruct() throws IOException {
    var hostAndPort = HostAndPort.from(nodes);
    redisCluster =
        RedisCluster.newRedisCluster()
            .sentinelPorts(List.of(hostAndPort.getPort()))
            .sentinelCount(1)
            .quorumSize(1)
            .ephemeralServers()
            .replicationGroup(master, 1)
            .build();

    redisCluster.start();
  }

  @PreDestroy
  public void preDestroy() throws IOException {
    redisCluster.stop();
  }

  @Bean
  public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory connectionFactory) {
    RedisTemplate<String, String> redisTemplate = new RedisTemplate<>();
    redisTemplate.setConnectionFactory(connectionFactory);
    redisTemplate.setKeySerializer(new StringRedisSerializer());
    redisTemplate.setValueSerializer(new StringRedisSerializer());
    return redisTemplate;
  }
}
