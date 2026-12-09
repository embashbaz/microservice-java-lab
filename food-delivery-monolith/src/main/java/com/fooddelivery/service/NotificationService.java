package com.fooddelivery.service;

import com.fooddelivery.model.Customer;
import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.Order;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Stand-in for an email / SMS / push provider. Messages are only logged.
 */
@Slf4j
@Service
public class NotificationService {

    private final long simulatedDelayMs;

    public NotificationService(@Value("${app.notification.simulated-delay-ms:0}") long simulatedDelayMs) {
        this.simulatedDelayMs = simulatedDelayMs;
    }

    public void sendOrderConfirmation(Order order) {
        send(order.getCustomer(), "Order #%d confirmed. Total: %s. We'll keep you posted!"
                .formatted(order.getId(), order.getTotalAmount()));
    }

    public void notifyRestaurantOfNewOrder(Order order) {
        send(order.getRestaurant().getOwner(), "New order #%d for %s (%d item lines)"
                .formatted(order.getId(), order.getRestaurant().getName(), order.getItems().size()));
    }

    public void sendOrderStatusUpdate(Order order) {
        send(order.getCustomer(), "Order #%d is now %s".formatted(order.getId(), order.getStatus()));
    }

    public void sendOrderCancelled(Order order) {
        send(order.getCustomer(), "Order #%d has been cancelled".formatted(order.getId()));
        send(order.getRestaurant().getOwner(), "Order #%d was cancelled".formatted(order.getId()));
    }

    public void notifyDriverAssigned(Delivery delivery) {
        send(delivery.getDriver(), "New delivery #%d: pick up at %s, drop off at %s"
                .formatted(delivery.getId(), delivery.getPickupAddress(), delivery.getDeliveryAddress()));
    }

    public void sendDeliveryStatusUpdate(Delivery delivery) {
        Order order = delivery.getOrder();
        send(order.getCustomer(), "Delivery for order #%d is now %s"
                .formatted(order.getId(), delivery.getStatus()));
    }

    private void send(Customer recipient, String message) {
        if (simulatedDelayMs > 0) {
            try {
                Thread.sleep(simulatedDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        log.info("[NOTIFICATION] to={} <{}> :: {}", recipient.getUsername(), recipient.getEmail(), message);
    }
}
