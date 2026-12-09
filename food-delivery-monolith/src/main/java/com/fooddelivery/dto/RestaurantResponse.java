package com.fooddelivery.dto;

import com.fooddelivery.model.Restaurant;

public record RestaurantResponse(
        Long id,
        String name,
        String description,
        String cuisineType,
        String address,
        String city,
        String phone,
        boolean active,
        Integer estimatedDeliveryMinutes,
        Long ownerId,
        String ownerName
) {
    public static RestaurantResponse from(Restaurant r) {
        return new RestaurantResponse(r.getId(), r.getName(), r.getDescription(), r.getCuisineType(), r.getAddress(),
                r.getCity(), r.getPhone(), r.isActive(), r.getEstimatedDeliveryMinutes(),
                r.getOwner().getId(), r.getOwner().getFullName());
    }
}
