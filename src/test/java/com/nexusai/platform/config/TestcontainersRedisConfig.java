package com.nexusai.platform.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersRedisConfig {

    private static final DockerImageName REDIS_IMAGE =
            DockerImageName.parse("redis/redis-stack-server:7.4.0-v1");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(REDIS_IMAGE)
            .withExposedPorts(6379)
            .withEnv("REDIS_ARGS", "--save '' --appendonly no")
            .withReuse(true);

    public static String redisHost() {
        return REDIS.getHost();
    }

    public static int redisPort() {
        return REDIS.getFirstMappedPort();
    }
}
