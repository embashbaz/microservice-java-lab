package com.fooddelivery.controller;

import com.fooddelivery.dto.AssignDriverRequest;
import com.fooddelivery.dto.DeliveryResponse;
import com.fooddelivery.dto.UpdateDeliveryStatusRequest;
import com.fooddelivery.model.DeliveryStatus;
import com.fooddelivery.security.AuthenticatedUser;
import com.fooddelivery.service.DeliveryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Deliveries")
@RestController
@RequestMapping("/api/deliveries")
@RequiredArgsConstructor
public class DeliveryController {

    private final DeliveryService deliveryService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<DeliveryResponse> getAll(@RequestParam(required = false) DeliveryStatus status) {
        return deliveryService.getAll(status);
    }

    @GetMapping("/my")
    public List<DeliveryResponse> myDeliveries(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return deliveryService.getMine(currentUser);
    }

    @GetMapping("/order/{orderId}")
    public DeliveryResponse getByOrder(@PathVariable Long orderId,
                                       @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return deliveryService.getByOrderId(orderId, currentUser);
    }

    /**
     * New in the microservice: creates the delivery for an order by fetching it from order-service.
     * Before Phase 6 this is how deliveries are created; afterwards OrderPlacedEvent does it
     * automatically and this stays as a manual recovery tool.
     */
    @PostMapping("/order/{orderId}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public DeliveryResponse createForOrder(@PathVariable Long orderId) {
        return deliveryService.createForOrder(orderId);
    }

    @GetMapping("/{id}")
    public DeliveryResponse getById(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return deliveryService.getById(id, currentUser);
    }

    @PutMapping("/{id}/driver")
    @PreAuthorize("hasRole('ADMIN')")
    public DeliveryResponse assignDriver(@PathVariable Long id, @Valid @RequestBody AssignDriverRequest request) {
        return deliveryService.assignDriver(id, request.driverId());
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('DRIVER', 'ADMIN')")
    public DeliveryResponse updateStatus(@PathVariable Long id,
                                         @Valid @RequestBody UpdateDeliveryStatusRequest request,
                                         @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return deliveryService.updateStatus(id, request.status(), currentUser);
    }
}
