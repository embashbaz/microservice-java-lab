package com.fooddelivery.client;

/** order-service's own view of a customer: only the fields it needs. Unknown JSON fields are ignored. */
public record CustomerDto(Long id, String firstName, String lastName, String deliveryAddress) {

    public String fullName() {
        return firstName + " " + lastName;
    }
}
