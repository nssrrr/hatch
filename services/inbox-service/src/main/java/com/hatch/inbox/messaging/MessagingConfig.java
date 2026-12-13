package com.hatch.inbox.messaging;

import com.hatch.events.ConversationHandedOver;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.MessageSent;
import com.hatch.events.MessageStatus;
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
    public static final String MESSAGE_RECEIVED_QUEUE = "inbox-service.message.received";
    public static final String MESSAGE_RECEIVED_DEAD_LETTERS = MESSAGE_RECEIVED_QUEUE + ".dlq";
    public static final String MESSAGE_SENT_QUEUE = "inbox-service.message.sent";
    public static final String MESSAGE_SENT_DEAD_LETTERS = MESSAGE_SENT_QUEUE + ".dlq";
    public static final String MESSAGE_STATUS_QUEUE = "inbox-service.message.status";
    public static final String MESSAGE_STATUS_DEAD_LETTERS = MESSAGE_STATUS_QUEUE + ".dlq";
    public static final String MESSAGE_SEND_QUEUE = "inbox-service.message.send";
    public static final String MESSAGE_SEND_DEAD_LETTERS = MESSAGE_SEND_QUEUE + ".dlq";
    public static final String CONVERSATION_HANDED_OVER_QUEUE = "inbox-service.conversation.handed_over";
    public static final String CONVERSATION_HANDED_OVER_DEAD_LETTERS = CONVERSATION_HANDED_OVER_QUEUE + ".dlq";

    // Every service declares the shared exchange. Declaring is idempotent, so it doesn't matter which service starts first.
    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    // An event that still fails after the listener's retries (application.yml) is rejected, and RabbitMQ moves it to
    // the dead-letter queue, where it waits to be looked at instead of blocking the queue or vanishing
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
    Queue messageSentQueue() {
        return QueueBuilder.durable(MESSAGE_SENT_QUEUE).deadLetterExchange("").deadLetterRoutingKey(MESSAGE_SENT_DEAD_LETTERS).build();
    }

    @Bean
    Queue messageSentDeadLetters() {
        return QueueBuilder.durable(MESSAGE_SENT_DEAD_LETTERS).build();
    }

    @Bean
    Binding messageSentBinding() {
        return BindingBuilder.bind(messageSentQueue()).to(eventsExchange()).with(MessageSent.ROUTING_KEY);
    }

    @Bean
    Queue messageStatusQueue() {
        return QueueBuilder.durable(MESSAGE_STATUS_QUEUE).deadLetterExchange("").deadLetterRoutingKey(MESSAGE_STATUS_DEAD_LETTERS).build();
    }

    @Bean
    Queue messageStatusDeadLetters() {
        return QueueBuilder.durable(MESSAGE_STATUS_DEAD_LETTERS).build();
    }

    @Bean
    Binding messageStatusBinding() {
        return BindingBuilder.bind(messageStatusQueue()).to(eventsExchange()).with(MessageStatus.ROUTING_KEY);
    }

    // The bots' messages come only as message.send, the request flow-engine sends the connector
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

    @Bean
    Queue conversationHandedOverQueue() {
        return QueueBuilder.durable(CONVERSATION_HANDED_OVER_QUEUE).deadLetterExchange("").deadLetterRoutingKey(CONVERSATION_HANDED_OVER_DEAD_LETTERS).build();
    }

    @Bean
    Queue conversationHandedOverDeadLetters() {
        return QueueBuilder.durable(CONVERSATION_HANDED_OVER_DEAD_LETTERS).build();
    }

    @Bean
    Binding conversationHandedOverBinding() {
        return BindingBuilder.bind(conversationHandedOverQueue()).to(eventsExchange()).with(ConversationHandedOver.ROUTING_KEY);
    }

    // Events travel as JSON, so any service can read them without sharing Java serialisation
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
