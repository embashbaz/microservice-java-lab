package com.fooddelivery.dto;

import com.fooddelivery.model.Order;
import com.fooddelivery.model.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Changes from the monolith: deliveryId, deliveryStatus and driverName were removed (delivery data
 * belongs to delivery-service: GET /api/deliveries/order/{orderId}); restaurantOwnerId and
 * pickupAddress were added because delivery-service reads them when it creates a delivery.
 */
public record OrderResponse(
        Long id,
        OrderStatus status,
        Long customerId,
        String customerName,
        Long restaurantId,
        String restaurantName,
        Long restaurantOwnerId,
        String pickupAddress,
        List<OrderItemResponse> items,
        BigDecimal totalAmount,
        String deliveryAddress,
        String specialInstructions,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static OrderResponse from(Order o) {
        return new OrderResponse(
                o.getId(),
                o.getStatus(),
                o.getCustomerId(),
                o.getCustomerName(),
                o.getRestaurantId(),
                o.getRestaurantName(),
                o.getRestaurantOwnerId(),
                o.getPickupAddress(),
                o.getItems().stream().map(OrderItemResponse::from).toList(),
                o.getTotalAmount(),
                o.getDeliveryAddress(),
                o.getSpecialInstructions(),
                o.getCreatedAt(),
                o.getUpdatedAt());
    }
}
