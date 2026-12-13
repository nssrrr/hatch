package com.hatch.engine;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

// Real Postgres and RabbitMQ for tests, the same versions as infra/docker-compose.yml. Needs Docker running.
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    // A made-up ENGINE_ENCRYPTION_KEY for the tests that make webhook secrets, as a @SpringBootTest property. The Webhook
    // tests all use it with the localhost setting, so they share one Spring context.
    public static final String ENCRYPTION_KEY = "hatch.engine.encryption-key=00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4-management-alpine"));
    }
}
