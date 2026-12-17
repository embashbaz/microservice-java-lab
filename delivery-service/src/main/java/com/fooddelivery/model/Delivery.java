package com.fooddelivery.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A delivery. The order lives in order-service and the driver in customer-service, so both are
 * referenced by ID. Values a driver needs on the road (addresses, names, phone) are copied in,
 * so reading a delivery never needs a remote call.
 */
@Entity
@Table(name = "deliveries")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** ID of an order in order-service. Unique: at most one delivery per order. No foreign key. */
    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    /** Copied from the order: used for "my deliveries" and permission checks. */
    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(nullable = false, length = 130)
    private String customerName;

    /** Copied from the order: lets the restaurant owner view the delivery. */
    @Column(name = "restaurant_owner_id", nullable = false)
    private Long restaurantOwnerId;

    @Column(nullable = false, length = 120)
    private String restaurantName;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal orderTotal;

    /** ID of a DRIVER account in customer-service. Null while the delivery is PENDING. */
    @Column(name = "driver_id")
    private Long driverId;

    @Column(length = 130)
    private String driverName;

    @Column(length = 30)
    private String driverPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryStatus status;

    @Column(nullable = false)
    private String pickupAddress;

    @Column(nullable = false)
    private String deliveryAddress;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime assignedAt;

    private LocalDateTime pickedUpAt;

    private LocalDateTime deliveredAt;
}
