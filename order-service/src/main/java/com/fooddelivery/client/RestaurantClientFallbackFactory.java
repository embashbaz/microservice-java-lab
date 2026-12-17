package com.fooddelivery.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/** Runs instead of the real call when restaurant-service fails or its circuit is open. */
@Component
public class RestaurantClientFallbackFactory implements FallbackFactory<RestaurantClient> {

    private static final String SERVICE = "Restaurant service";

    @Override
    public RestaurantClient create(Throwable cause) {
        return new RestaurantClient() {
            @Override
            public RestaurantDto getRestaurant(Long id) {
                throw RemoteFailures.translate(cause, SERVICE, "Restaurant not found with id " + id);
            }

            @Override
            public List<MenuItemDto> getMenu(Long id) {
                throw RemoteFailures.translate(cause, SERVICE, "Restaurant not found with id " + id);
            }
        };
    }
}