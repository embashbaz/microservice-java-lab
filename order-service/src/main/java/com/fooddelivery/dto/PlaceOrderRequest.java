package com.fooddelivery.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PlaceOrderRequest(
        @NotNull Long restaurantId,
        @NotEmpty @Valid List<OrderItemRequest> items,
        /** Optional. Falls back to the customer's saved delivery address. */
        String deliveryAddress,
        @Size(max = 500) String specialInstructions
) {
}
