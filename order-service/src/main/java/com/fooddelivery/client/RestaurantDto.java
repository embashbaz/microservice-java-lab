package com.fooddelivery.client;

/** order-service's own view of a restaurant: only the fields it needs. */
public record RestaurantDto(Long id, String name, String address, String city, boolean active, Long ownerId) {
}
