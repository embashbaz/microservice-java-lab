package com.fooddelivery.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record RestaurantRequest(
        @NotBlank String name,
        String description,
        @NotBlank String cuisineType,
        @NotBlank String address,
        @NotBlank String city,
        String phone,
        @Min(1) Integer estimatedDeliveryMinutes,
        /** Optional. Defaults to true on create; unchanged on update when omitted. */
        Boolean active
) {
}
