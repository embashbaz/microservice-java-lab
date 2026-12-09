package com.fooddelivery.controller;

import com.fooddelivery.dto.OrderResponse;
import com.fooddelivery.dto.PlaceOrderRequest;
import com.fooddelivery.dto.UpdateOrderStatusRequest;
import com.fooddelivery.security.AuthenticatedUser;
import com.fooddelivery.service.OrderService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Orders")
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private static final String OWNER_OR_ADMIN = "hasAnyRole('RESTAURANT_OWNER', 'ADMIN')";

    private final OrderService orderService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse placeOrder(@Valid @RequestBody PlaceOrderRequest request,
                                    @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.placeOrder(request, currentUser);
    }

    @GetMapping("/my")
    public List<OrderResponse> myOrders(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.getMyOrders(currentUser);
    }

    @GetMapping("/incoming")
    @PreAuthorize(OWNER_OR_ADMIN)
    public List<OrderResponse> incomingOrders(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.getIncomingOrders(currentUser);
    }

    @GetMapping("/restaurant/{restaurantId}")
    @PreAuthorize(OWNER_OR_ADMIN)
    public List<OrderResponse> ordersForRestaurant(@PathVariable Long restaurantId,
                                                   @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.getOrdersForRestaurant(restaurantId, currentUser);
    }

    @GetMapping("/{id}")
    public OrderResponse getById(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.getById(id, currentUser);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(OWNER_OR_ADMIN)
    public OrderResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateOrderStatusRequest request,
                                      @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.updateStatus(id, request.status(), currentUser);
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return orderService.cancel(id, currentUser);
    }
}
