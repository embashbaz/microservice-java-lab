package com.fooddelivery.messaging;

import com.fooddelivery.config.RabbitConfig;
import com.fooddelivery.event.OrderCancelledEvent;
import com.fooddelivery.event.OrderPlacedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Forwards domain events to RabbitMQ only AFTER the database transaction commits, so consumers
 * never hear about changes that were rolled back. fallbackExecution = true: also publish when
 * there is no transaction (placeOrder deliberately runs without one).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RabbitEventRelay {

    private final RabbitTemplate rabbitTemplate;

    // ── one @TransactionalEventListener method per event this service PUBLISHES (see below) ──

    private void send(String routingKey, Object event) {
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, routingKey, event);
            log.info("Published {} with key '{}'", event.getClass().getSimpleName(), routingKey);
        } catch (AmqpException e) {
            // RabbitMQ is down: the order is already saved, so don't fail the user's request.
            log.error("Could not publish {}: needs manual replay", event, e);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(OrderPlacedEvent event) {
        send(RabbitConfig.ORDER_PLACED_KEY, event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(OrderCancelledEvent event) {
        send(RabbitConfig.ORDER_CANCELLED_KEY, event);
    }
}