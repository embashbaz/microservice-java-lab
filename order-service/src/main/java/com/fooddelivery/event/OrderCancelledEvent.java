package com.fooddelivery.event;

import java.time.Instant;

public record OrderCancelledEvent(Long orderId, Long customerId, Long restaurantOwnerId, Instant occurredAt) {
}