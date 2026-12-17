package com.fooddelivery.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class OrderClientFallbackFactory implements FallbackFactory<OrderClient> {

    @Override
    public OrderClient create(Throwable cause) {
        return id -> {
            throw RemoteFailures.translate(cause, "Order service", "Order not found with id " + id);
        };
    }
}