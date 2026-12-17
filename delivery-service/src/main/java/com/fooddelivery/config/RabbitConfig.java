package com.fooddelivery.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "food.events";
    public static final String DEAD_LETTER_EXCHANGE = "food.events.dlx";

    public static final String ORDER_PLACED_KEY = "order.placed";
    public static final String ORDER_CANCELLED_KEY = "order.cancelled";
    public static final String DELIVERY_STATUS_KEY = "delivery.status.updated";

    @Bean
    public TopicExchange eventsExchange() {
        return new TopicExchange(EXCHANGE);          // durable: survives a RabbitMQ restart
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE);
    }

    /** Send and receive events as JSON. Uses Spring Boot's ObjectMapper, so Instant etc. just work. */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    /**
     * A queue bound to the events exchange, plus its own dead letter queue "<queue>.dlq".
     * Messages that fail all retries are routed there instead of being lost.
     */
    static Declarables queueWithDeadLetter(String queue, String routingKey,
                                           TopicExchange events, DirectExchange dlx) {
        Queue main = QueueBuilder.durable(queue)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(queue + ".dlq")
                .build();
        Queue dlq = QueueBuilder.durable(queue + ".dlq").build();
        return new Declarables(
                main,
                dlq,
                BindingBuilder.bind(main).to(events).with(routingKey),
                BindingBuilder.bind(dlq).to(dlx).with(queue + ".dlq"));
    }

    // ── queue beans: different in each service, see below ──
    public static final String ORDER_PLACED_QUEUE = "delivery-service.order-placed";
    public static final String ORDER_CANCELLED_QUEUE = "delivery-service.order-cancelled";

    @Bean
    public Declarables orderPlacedQueue(TopicExchange eventsExchange, DirectExchange deadLetterExchange) {
        return queueWithDeadLetter(ORDER_PLACED_QUEUE, ORDER_PLACED_KEY, eventsExchange, deadLetterExchange);
    }

    @Bean
    public Declarables orderCancelledQueue(TopicExchange eventsExchange, DirectExchange deadLetterExchange) {
        return queueWithDeadLetter(ORDER_CANCELLED_QUEUE, ORDER_CANCELLED_KEY, eventsExchange, deadLetterExchange);
    }
}