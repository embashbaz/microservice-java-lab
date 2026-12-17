package com.fooddelivery.event;

import java.time.Instant;

/** Published by delivery-service when a driver picks up or delivers an order. */
public record DeliveryStatusUpdatedEvent(
        Long deliveryId,
        Long orderId,
        Long customerId,
        String status,          // PICKED_UP or DELIVERED. A String, so neither side needs the other's enum
        Long driverId,
        Instant occurredAt) {
}