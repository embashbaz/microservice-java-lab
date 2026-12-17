package com.fooddelivery.client;

import java.math.BigDecimal;

/**
 * delivery-service's own view of an order: only the fields it needs. The status is kept as a
 * String so this service does not need a copy of order-service's OrderStatus enum.
 */
public record OrderDto(
        Long id,
        String status,
        Long customerId,
        String customerName,
        String restaurantName,
        Long restaurantOwnerId,
        String pickupAddress,
        String deliveryAddress,
        BigDecimal totalAmount
) {
    public boolean isCancelled() {
        return "CANCELLED".equals(status);
    }
}
