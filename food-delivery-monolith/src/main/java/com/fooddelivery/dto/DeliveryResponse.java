package com.fooddelivery.dto;

import com.fooddelivery.model.Customer;
import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;
import com.fooddelivery.model.Order;
import com.fooddelivery.model.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DeliveryResponse(
        Long id,
        DeliveryStatus status,
        Long orderId,
        OrderStatus orderStatus,
        BigDecimal orderTotal,
        String restaurantName,
        String pickupAddress,
        Long customerId,
        String customerName,
        String customerPhone,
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
        Order o = d.getOrder();
        Customer customer = o.getCustomer();
        Customer driver = d.getDriver();
        return new DeliveryResponse(
                d.getId(),
                d.getStatus(),
                o.getId(),
                o.getStatus(),
                o.getTotalAmount(),
                o.getRestaurant().getName(),
                d.getPickupAddress(),
                customer.getId(),
                customer.getFullName(),
                customer.getPhone(),
                d.getDeliveryAddress(),
                driver != null ? driver.getId() : null,
                driver != null ? driver.getFullName() : null,
                driver != null ? driver.getPhone() : null,
                d.getCreatedAt(),
                d.getAssignedAt(),
                d.getPickedUpAt(),
                d.getDeliveredAt());
    }
}
