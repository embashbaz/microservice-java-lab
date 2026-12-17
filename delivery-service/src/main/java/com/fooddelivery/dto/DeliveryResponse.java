package com.fooddelivery.dto;

import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Changes from the monolith: orderStatus and customerPhone were removed (they belong to
 * order-service and customer-service). Everything else is served from this service's own table.
 */
public record DeliveryResponse(
        Long id,
        DeliveryStatus status,
        Long orderId,
        BigDecimal orderTotal,
        String restaurantName,
        String pickupAddress,
        Long customerId,
        String customerName,
        String deliveryAddress,
        Long driverId,
        String driverName,
        String driverPhone,
        LocalDateTime createdAt,
        LocalDateTime assignedAt,
        LocalDateTime pickedUpAt,
        LocalDateTime deliveredAt
) {
    public static DeliveryResponse from(Delivery d) {
        return new DeliveryResponse(
                d.getId(),
                d.getStatus(),
                d.getOrderId(),
                d.getOrderTotal(),
                d.getRestaurantName(),
                d.getPickupAddress(),
                d.getCustomerId(),
                d.getCustomerName(),
                d.getDeliveryAddress(),
                d.getDriverId(),
                d.getDriverName(),
                d.getDriverPhone(),
                d.getCreatedAt(),
                d.getAssignedAt(),
                d.getPickedUpAt(),
                d.getDeliveredAt());
    }
}
