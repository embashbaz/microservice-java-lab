package com.fooddelivery.dto;

import com.fooddelivery.model.OrderItem;

import java.math.BigDecimal;

public record OrderItemResponse(
        Long menuItemId,
        String menuItemName,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal subtotal
) {
    public static OrderItemResponse from(OrderItem i) {
        return new OrderItemResponse(i.getMenuItem().getId(), i.getMenuItem().getName(), i.getQuantity(),
                i.getUnitPrice(), i.getSubtotal());
    }
}
