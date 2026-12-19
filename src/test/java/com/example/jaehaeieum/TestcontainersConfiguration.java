package com.example.jaehaeieum;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.example.jaehaeieum.ai.AiClient;
import com.example.jaehaeieum.ai.AiProperties;
import com.example.jaehaeieum.ai.FixtureAiClient;

import tools.jackson.databind.ObjectMapper;

/** 테스트용 PostgreSQL. 로컬 개발용 docker-compose.yml과 같은 이미지를 쓴다. Docker가 필요하다. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:17-alpine");
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "test.ai.fixture", havingValue = "true", matchIfMissing = true)
    AiClient fixtureAiClient(AiProperties properties, ObjectMapper mapper) {
        return new FixtureAiClient(properties, mapper);
    }
}
