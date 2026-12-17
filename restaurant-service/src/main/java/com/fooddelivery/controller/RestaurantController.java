package com.fooddelivery.controller;

import com.fooddelivery.dto.MenuItemRequest;
import com.fooddelivery.dto.MenuItemResponse;
import com.fooddelivery.dto.RestaurantRequest;
import com.fooddelivery.dto.RestaurantResponse;
import com.fooddelivery.security.AuthenticatedUser;
import com.fooddelivery.service.RestaurantService;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Restaurants and menus")
@RestController
@RequestMapping("/api/restaurants")
@RequiredArgsConstructor
public class RestaurantController {

    private static final String OWNER_OR_ADMIN = "hasAnyRole('RESTAURANT_OWNER', 'ADMIN')";

    private final RestaurantService restaurantService;

    @SecurityRequirements
    @GetMapping
    public List<RestaurantResponse> search(@RequestParam(required = false) String city,
                                           @RequestParam(required = false) String cuisine) {
        return restaurantService.search(city, cuisine);
    }

    @SecurityRequirements
    @GetMapping("/{id}")
    public RestaurantResponse getById(@PathVariable Long id) {
        return restaurantService.getById(id);
    }

    @SecurityRequirements
    @GetMapping("/{id}/menu")
    public List<MenuItemResponse> getMenu(@PathVariable Long id,
                                          @RequestParam(defaultValue = "false") boolean availableOnly) {
        return restaurantService.getMenu(id, availableOnly);
    }

    @SecurityRequirements
    @GetMapping("/{id}/menu/{itemId}")
    public MenuItemResponse getMenuItem(@PathVariable Long id, @PathVariable Long itemId) {
        return restaurantService.getMenuItem(id, itemId);
    }

    @PostMapping
    @PreAuthorize(OWNER_OR_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public RestaurantResponse create(@Valid @RequestBody RestaurantRequest request,
                                     @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return restaurantService.create(request, currentUser);
    }

    @PutMapping("/{id}")
    @PreAuthorize(OWNER_OR_ADMIN)
    public RestaurantResponse update(@PathVariable Long id, @Valid @RequestBody RestaurantRequest request,
                                     @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return restaurantService.update(id, request, currentUser);
    }

    @PostMapping("/{id}/menu")
    @PreAuthorize(OWNER_OR_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public MenuItemResponse addMenuItem(@PathVariable Long id, @Valid @RequestBody MenuItemRequest request,
                                        @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return restaurantService.addMenuItem(id, request, currentUser);
    }

    @PutMapping("/{id}/menu/{itemId}")
    @PreAuthorize(OWNER_OR_ADMIN)
    public MenuItemResponse updateMenuItem(@PathVariable Long id, @PathVariable Long itemId,
                                           @Valid @RequestBody MenuItemRequest request,
                                           @AuthenticationPrincipal AuthenticatedUser currentUser) {
        return restaurantService.updateMenuItem(id, itemId, request, currentUser);
    }

    @DeleteMapping("/{id}/menu/{itemId}")
    @PreAuthorize(OWNER_OR_ADMIN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMenuItem(@PathVariable Long id, @PathVariable Long itemId,
                               @AuthenticationPrincipal AuthenticatedUser currentUser) {
        restaurantService.removeMenuItem(id, itemId, currentUser);
    }
}
