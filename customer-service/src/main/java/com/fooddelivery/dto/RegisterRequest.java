package com.fooddelivery.dto;

import com.fooddelivery.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @NotBlank @Email String email,
        @NotBlank @Size(min = 8, max = 100) String password,
        @NotBlank String firstName,
        @NotBlank String lastName,
        String phone,
        String deliveryAddress,
        String city,
        /** Optional. Defaults to CUSTOMER. ADMIN accounts cannot be self-registered. */
        Role role
) {
}
