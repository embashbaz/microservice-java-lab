package com.fooddelivery.model;

public enum DeliveryStatus {
    /** Created, but no driver was available yet. */
    PENDING,
    ASSIGNED,
    PICKED_UP,
    DELIVERED,
    CANCELLED
}
