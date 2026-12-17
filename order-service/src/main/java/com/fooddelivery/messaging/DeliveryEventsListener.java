package com.fooddelivery.messaging;

import com.fooddelivery.config.RabbitConfig;
import com.fooddelivery.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.service.NotificationService;
import com.fooddelivery.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeliveryEventsListener {

    private final OrderService orderService;
    private final NotificationService notificationService;

    @RabbitListener(queues = RabbitConfig.DELIVERY_STATUS_QUEUE)
    public void onDeliveryStatusUpdated(DeliveryStatusUpdatedEvent event) {
        log.info("Received DeliveryStatusUpdatedEvent: order #{} -> {}", event.orderId(), event.status());
        orderService.applyDeliveryStatus(event.orderId(), event.status());
        notificationService.send("customer#" + event.customerId(),
                "Delivery for order #%d is now %s".formatted(event.orderId(), event.status()));
    }
}