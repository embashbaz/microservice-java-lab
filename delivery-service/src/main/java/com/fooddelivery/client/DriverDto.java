package com.fooddelivery.client;

/** delivery-service's own view of a driver account in customer-service. */
public record DriverDto(Long id, String firstName, String lastName, String phone) {

    public String fullName() {
        return firstName + " " + lastName;
    }
}
