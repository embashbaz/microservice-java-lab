package com.fooddelivery.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class CustomerClientFallbackFactory implements FallbackFactory<CustomerClient> {

    @Override
    public CustomerClient create(Throwable cause) {
        return id -> {
            throw RemoteFailures.translate(cause, "Customer service", "Customer not found with id " + id);
        };
    }
}