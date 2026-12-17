package com.fooddelivery.dto;

import com.fooddelivery.model.Customer;
import com.fooddelivery.model.Role;

import java.time.LocalDateTime;

public record CustomerResponse(
        Long id,
        String username,
        String email,
        String firstName,
        String lastName,
        String phone,
        String deliveryAddress,
        String city,
        Role role,
        LocalDateTime createdAt
) {
    public static CustomerResponse from(Customer c) {
        return new CustomerResponse(c.getId(), c.getUsername(), c.getEmail(), c.getFirstName(), c.getLastName(),
                c.getPhone(), c.getDeliveryAddress(), c.getCity(), c.getRole(), c.getCreatedAt());
    }
}
