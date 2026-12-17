package com.fooddelivery.dto;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresInMs,
        CustomerResponse customer
) {
}
