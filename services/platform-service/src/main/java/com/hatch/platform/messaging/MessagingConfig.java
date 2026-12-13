package com.hatch.platform.messaging;

import com.hatch.events.AccountConnected;
import com.hatch.events.FlowRunCompleted;
import com.hatch.events.MessageReceived;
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
    public static final String ACCOUNT_CONNECTED_QUEUE = "platform-service.account.connected";
    public static final String ACCOUNT_CONNECTED_DEAD_LETTERS = ACCOUNT_CONNECTED_QUEUE + ".dlq";
    public static final String MESSAGE_RECEIVED_QUEUE = "platform-service.message.received";
    public static final String MESSAGE_RECEIVED_DEAD_LETTERS = MESSAGE_RECEIVED_QUEUE + ".dlq";
    public static final String FLOW_RUN_COMPLETED_QUEUE = "platform-service.flow.run.completed";
    public static final String FLOW_RUN_COMPLETED_DEAD_LETTERS = FLOW_RUN_COMPLETED_QUEUE + ".dlq";
    // Our own copy of message.send, for the badges a person's replies and templates earn. The connector has its own.
    public static final String MESSAGE_SEND_QUEUE = "platform-service.message.send";
    public static final String MESSAGE_SEND_DEAD_LETTERS = MESSAGE_SEND_QUEUE + ".dlq";

    // Every service declares the shared exchange. Declaring is idempotent, so it doesn't matter which service starts first.
    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    // An event that still fails after the listener's retries (application.yml) is rejected, and RabbitMQ moves it to
    // the dead-letter queue, where it waits to be looked at instead of blocking the queue or vanishing
    @Bean
    Queue accountConnectedQueue() {
        return QueueBuilder.durable(ACCOUNT_CONNECTED_QUEUE).deadLetterExchange("").deadLetterRoutingKey(ACCOUNT_CONNECTED_DEAD_LETTERS).build();
    }

    @Bean
    Queue accountConnectedDeadLetters() {
        return QueueBuilder.durable(ACCOUNT_CONNECTED_DEAD_LETTERS).build();
    }

    @Bean
    Binding accountConnectedBinding() {
        return BindingBuilder.bind(accountConnectedQueue()).to(eventsExchange()).with(AccountConnected.ROUTING_KEY);
    }

    @Bean
    Queue messageReceivedQueue() {
        return QueueBuilder.durable(MESSAGE_RECEIVED_QUEUE).deadLetterExchange("").deadLetterRoutingKey(MESSAGE_RECEIVED_DEAD_LETTERS).build();
    }

    @Bean
    Queue messageReceivedDeadLetters() {
        return QueueBuilder.durable(MESSAGE_RECEIVED_DEAD_LETTERS).build();
    }

    @Bean
    Binding messageReceivedBinding() {
        return BindingBuilder.bind(messageReceivedQueue()).to(eventsExchange()).with(MessageReceived.ROUTING_KEY);
    }

    @Bean
    Queue flowRunCompletedQueue() {
        return QueueBuilder.durable(FLOW_RUN_COMPLETED_QUEUE).deadLetterExchange("").deadLetterRoutingKey(FLOW_RUN_COMPLETED_DEAD_LETTERS).build();
    }

    @Bean
    Queue flowRunCompletedDeadLetters() {
        return QueueBuilder.durable(FLOW_RUN_COMPLETED_DEAD_LETTERS).build();
    }

    @Bean
    Binding flowRunCompletedBinding() {
        return BindingBuilder.bind(flowRunCompletedQueue()).to(eventsExchange()).with(FlowRunCompleted.ROUTING_KEY);
    }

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

    // Events travel as JSON, so any service can read them without sharing Java serialisation
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
