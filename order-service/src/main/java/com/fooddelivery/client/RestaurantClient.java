package com.fooddelivery.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "restaurant-service", fallbackFactory = RestaurantClientFallbackFactory.class)
public interface RestaurantClient {

    @GetMapping("/api/restaurants/{id}")
    RestaurantDto getRestaurant(@PathVariable("id") Long id);

    @GetMapping("/api/restaurants/{id}/menu")
    List<MenuItemDto> getMenu(@PathVariable("id") Long id);
}
