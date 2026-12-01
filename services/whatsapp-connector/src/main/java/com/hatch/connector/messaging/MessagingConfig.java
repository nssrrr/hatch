package com.hatch.connector.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MessagingConfig {

    public static final String EVENTS_EXCHANGE = "hatch.events";

    // Every service declares the shared exchange. Declaring is idempotent, so it doesn't matter which service starts first.
    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }
}
