package com.hatch.engine.messaging;

import com.hatch.events.ConversationHandedBack;
import com.hatch.events.ConversationTakenOver;
import com.hatch.events.FlowPublished;
import com.hatch.events.FlowUnpublished;
import com.hatch.events.MessageReceived;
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
    public static final String FLOW_PUBLISHED_QUEUE = "flow-engine.flow.published";
    public static final String FLOW_PUBLISHED_DEAD_LETTERS = FLOW_PUBLISHED_QUEUE + ".dlq";
    public static final String FLOW_UNPUBLISHED_QUEUE = "flow-engine.flow.unpublished";
    public static final String FLOW_UNPUBLISHED_DEAD_LETTERS = FLOW_UNPUBLISHED_QUEUE + ".dlq";
    public static final String MESSAGE_RECEIVED_QUEUE = "flow-engine.message.received";
    public static final String MESSAGE_RECEIVED_DEAD_LETTERS = MESSAGE_RECEIVED_QUEUE + ".dlq";
    public static final String CONVERSATION_TAKEN_OVER_QUEUE = "flow-engine.conversation.taken_over";
    public static final String CONVERSATION_TAKEN_OVER_DEAD_LETTERS = CONVERSATION_TAKEN_OVER_QUEUE + ".dlq";
    public static final String CONVERSATION_HANDED_BACK_QUEUE = "flow-engine.conversation.handed_back";
    public static final String CONVERSATION_HANDED_BACK_DEAD_LETTERS = CONVERSATION_HANDED_BACK_QUEUE + ".dlq";

    // Every service declares the shared exchange. Declaring is idempotent, so it doesn't matter which service starts first.
    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    // An event that still fails after the listener's retries (application.yml) is rejected, and RabbitMQ moves it to
    // the dead-letter queue, where it waits to be looked at instead of blocking the queue or vanishing
    @Bean
    Queue flowPublishedQueue() {
        return QueueBuilder.durable(FLOW_PUBLISHED_QUEUE).deadLetterExchange("").deadLetterRoutingKey(FLOW_PUBLISHED_DEAD_LETTERS).build();
    }

    @Bean
    Queue flowPublishedDeadLetters() {
        return QueueBuilder.durable(FLOW_PUBLISHED_DEAD_LETTERS).build();
    }

    @Bean
    Binding flowPublishedBinding() {
        return BindingBuilder.bind(flowPublishedQueue()).to(eventsExchange()).with(FlowPublished.ROUTING_KEY);
    }

    @Bean
    Queue flowUnpublishedQueue() {
        return QueueBuilder.durable(FLOW_UNPUBLISHED_QUEUE).deadLetterExchange("").deadLetterRoutingKey(FLOW_UNPUBLISHED_DEAD_LETTERS).build();
    }

    @Bean
    Queue flowUnpublishedDeadLetters() {
        return QueueBuilder.durable(FLOW_UNPUBLISHED_DEAD_LETTERS).build();
    }

    @Bean
    Binding flowUnpublishedBinding() {
        return BindingBuilder.bind(flowUnpublishedQueue()).to(eventsExchange()).with(FlowUnpublished.ROUTING_KEY);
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
    Queue conversationTakenOverQueue() {
        return QueueBuilder.durable(CONVERSATION_TAKEN_OVER_QUEUE).deadLetterExchange("").deadLetterRoutingKey(CONVERSATION_TAKEN_OVER_DEAD_LETTERS).build();
    }

    @Bean
    Queue conversationTakenOverDeadLetters() {
        return QueueBuilder.durable(CONVERSATION_TAKEN_OVER_DEAD_LETTERS).build();
    }

    @Bean
    Binding conversationTakenOverBinding() {
        return BindingBuilder.bind(conversationTakenOverQueue()).to(eventsExchange()).with(ConversationTakenOver.ROUTING_KEY);
    }

    @Bean
    Queue conversationHandedBackQueue() {
        return QueueBuilder.durable(CONVERSATION_HANDED_BACK_QUEUE).deadLetterExchange("").deadLetterRoutingKey(CONVERSATION_HANDED_BACK_DEAD_LETTERS).build();
    }

    @Bean
    Queue conversationHandedBackDeadLetters() {
        return QueueBuilder.durable(CONVERSATION_HANDED_BACK_DEAD_LETTERS).build();
    }

    @Bean
    Binding conversationHandedBackBinding() {
        return BindingBuilder.bind(conversationHandedBackQueue()).to(eventsExchange()).with(ConversationHandedBack.ROUTING_KEY);
    }

    // Events travel as JSON, so any service can read them without sharing Java serialisation
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }
}
