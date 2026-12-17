package com.fooddelivery.dto;

import com.fooddelivery.model.Customer;

public record DriverResponse(Long id, String firstName, String lastName, String phone) {

    public static DriverResponse from(Customer c) {
        return new DriverResponse(c.getId(), c.getFirstName(), c.getLastName(), c.getPhone());
    }
}