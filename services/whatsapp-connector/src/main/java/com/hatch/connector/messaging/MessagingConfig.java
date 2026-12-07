package com.hatch.connector.messaging;

import com.hatch.events.MessageSend;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class MessagingConfig {

    public static final String EVENTS_EXCHANGE = "hatch.events";
    public static final String MESSAGE_SEND_QUEUE = "whatsapp-connector.message.send";
    public static final String MESSAGE_SEND_DEAD_LETTERS = MESSAGE_SEND_QUEUE + ".dlq";

    // Every service declares the shared exchange. Declaring is idempotent, so it doesn't matter which service starts first.
    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    // A send that still fails after the listener's retries (application.yml) is rejected, and RabbitMQ moves it to the
    // dead-letter queue, where it waits to be looked at instead of blocking the queue or vanishing
    @Bean
    Queue messageSendQueue() {
        return QueueBuilder.durable(MESSAGE_SEND_QUEUE).deadLetterExchange("").deadLetterRoutingKey(MESSAGE_SEND_DEAD_LETTERS).build();
    }

    @Bean
    Queue messageSendDeadLetters() {
        return QueueBuilder.durable(MESSAGE_SEND_DEAD_LETTERS).build();
    }

    @Bean
    Binding messageSendBinding() {
        return BindingBuilder.bind(messageSendQueue()).to(eventsExchange()).with(MessageSend.ROUTING_KEY);
    }

    // Events travel as JSON, so any service can read them without sharing Java serialisation. RabbitTemplate picks this up.
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
