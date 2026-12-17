package com.fooddelivery.event;

import java.math.BigDecimal;
import java.time.Instant;

/** Published by order-service after an order is saved. Carries everything consumers need. */
public record OrderPlacedEvent(
        Long orderId,
        Long customerId,
        String customerName,
        Long restaurantId,
        String restaurantName,
        Long restaurantOwnerId,
        String pickupAddress,
        String deliveryAddress,
        BigDecimal totalAmount,
        int itemCount,
        Instant occurredAt) {
}