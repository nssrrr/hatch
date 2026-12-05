package com.hatch.connector.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class MessagingConfig {

    public static final String EVENTS_EXCHANGE = "hatch.events";

    // Every service declares the shared exchange. Declaring is idempotent, so it doesn't matter which service starts first.
    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    // Events travel as JSON, so any service can read them without sharing Java serialisation. RabbitTemplate picks this up.
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
