package com.fooddelivery.client;

import java.math.BigDecimal;

/** order-service's own view of a menu item: only the fields it needs. */
public record MenuItemDto(Long id, Long restaurantId, String name, BigDecimal price, boolean available) {
}
