package com.fooddelivery.dto;

import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;
import com.fooddelivery.model.Order;
import com.fooddelivery.model.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(
        Long id,
        OrderStatus status,
        Long customerId,
        String customerName,
        Long restaurantId,
        String restaurantName,
        List<OrderItemResponse> items,
        BigDecimal totalAmount,
        String deliveryAddress,
        String specialInstructions,
        Long deliveryId,
        DeliveryStatus deliveryStatus,
        String driverName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static OrderResponse from(Order o) {
        Delivery d = o.getDelivery();
        return new OrderResponse(
                o.getId(),
                o.getStatus(),
                o.getCustomer().getId(),
                o.getCustomer().getFullName(),
                o.getRestaurant().getId(),
                o.getRestaurant().getName(),
                o.getItems().stream().map(OrderItemResponse::from).toList(),
                o.getTotalAmount(),
                o.getDeliveryAddress(),
                o.getSpecialInstructions(),
                d != null ? d.getId() : null,
                d != null ? d.getStatus() : null,
                d != null && d.getDriver() != null ? d.getDriver().getFullName() : null,
                o.getCreatedAt(),
                o.getUpdatedAt());
    }
}
