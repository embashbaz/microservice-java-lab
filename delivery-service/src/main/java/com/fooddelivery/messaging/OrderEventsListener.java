package com.fooddelivery.messaging;

import com.fooddelivery.config.RabbitConfig;
import com.fooddelivery.event.OrderCancelledEvent;
import com.fooddelivery.event.OrderPlacedEvent;
import com.fooddelivery.service.DeliveryService;
import com.fooddelivery.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventsListener {

    private final DeliveryService deliveryService;
    private final NotificationService notifications;

    @RabbitListener(queues = RabbitConfig.ORDER_PLACED_QUEUE)
    public void onOrderPlaced(OrderPlacedEvent event) {
        log.info("Received OrderPlacedEvent for order #{}", event.orderId());
        deliveryService.createFromEvent(event).ifPresent(delivery -> {
            // The three notifications that used to block placeOrder for ~1200 ms:
            notifications.send("customer#" + event.customerId(),
                    "Order #%d confirmed. Total: %s. We'll keep you posted!"
                            .formatted(event.orderId(), event.totalAmount()));
            notifications.send("restaurant-owner#" + event.restaurantOwnerId(),
                    "New order #%d for %s (%d item lines)"
                            .formatted(event.orderId(), event.restaurantName(), event.itemCount()));
            if (delivery.getDriverId() != null) {
                notifications.send("driver#" + delivery.getDriverId(),
                        "New delivery #%d: pick up at %s, drop off at %s"
                                .formatted(delivery.getId(), delivery.getPickupAddress(), delivery.getDeliveryAddress()));
            }
        });
    }

    @RabbitListener(queues = RabbitConfig.ORDER_CANCELLED_QUEUE)
    public void onOrderCancelled(OrderCancelledEvent event) {
        log.info("Received OrderCancelledEvent for order #{}", event.orderId());
        deliveryService.cancelForOrder(event.orderId());
        notifications.send("customer#" + event.customerId(), "Order #%d has been cancelled".formatted(event.orderId()));
        notifications.send("restaurant-owner#" + event.restaurantOwnerId(), "Order #%d was cancelled".formatted(event.orderId()));
    }
}