package com.fooddelivery.service;

import com.fooddelivery.dto.MenuItemRequest;
import com.fooddelivery.dto.MenuItemResponse;
import com.fooddelivery.dto.RestaurantRequest;
import com.fooddelivery.dto.RestaurantResponse;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.model.Customer;
import com.fooddelivery.model.MenuItem;
import com.fooddelivery.model.Restaurant;
import com.fooddelivery.repository.CustomerRepository;
import com.fooddelivery.repository.MenuItemRepository;
import com.fooddelivery.repository.RestaurantRepository;
import com.fooddelivery.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;
    private final CustomerRepository customerRepository;

    public List<RestaurantResponse> search(String city, String cuisine) {
        boolean hasCity = StringUtils.hasText(city);
        boolean hasCuisine = StringUtils.hasText(cuisine);
        List<Restaurant> restaurants;
        if (hasCity && hasCuisine) {
            restaurants = restaurantRepository.findByActiveTrueAndCityIgnoreCaseAndCuisineTypeIgnoreCase(city, cuisine);
        } else if (hasCity) {
            restaurants = restaurantRepository.findByActiveTrueAndCityIgnoreCase(city);
        } else if (hasCuisine) {
            restaurants = restaurantRepository.findByActiveTrueAndCuisineTypeIgnoreCase(cuisine);
        } else {
            restaurants = restaurantRepository.findByActiveTrue();
        }
        return restaurants.stream().map(RestaurantResponse::from).toList();
    }

    public RestaurantResponse getById(Long id) {
        return RestaurantResponse.from(findRestaurant(id));
    }

    @Transactional
    public RestaurantResponse create(RestaurantRequest request, AuthenticatedUser currentUser) {
        Customer owner = customerRepository.findById(currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Owner account not found"));
        Restaurant restaurant = Restaurant.builder()
                .name(request.name())
                .description(request.description())
                .cuisineType(request.cuisineType())
                .address(request.address())
                .city(request.city())
                .phone(request.phone())
                .estimatedDeliveryMinutes(request.estimatedDeliveryMinutes())
                .active(request.active() == null || request.active())
                .owner(owner)
                .build();
        return RestaurantResponse.from(restaurantRepository.save(restaurant));
    }

    @Transactional
    public RestaurantResponse update(Long id, RestaurantRequest request, AuthenticatedUser currentUser) {
        Restaurant restaurant = findRestaurant(id);
        requireOwnerOrAdmin(restaurant, currentUser);
        restaurant.setName(request.name());
        restaurant.setDescription(request.description());
        restaurant.setCuisineType(request.cuisineType());
        restaurant.setAddress(request.address());
        restaurant.setCity(request.city());
        restaurant.setPhone(request.phone());
        restaurant.setEstimatedDeliveryMinutes(request.estimatedDeliveryMinutes());
        if (request.active() != null) {
            restaurant.setActive(request.active());
        }
        return RestaurantResponse.from(restaurant);
    }

    public List<MenuItemResponse> getMenu(Long restaurantId, boolean availableOnly) {
        findRestaurant(restaurantId);
        List<MenuItem> items = availableOnly
                ? menuItemRepository.findByRestaurantIdAndAvailableTrue(restaurantId)
                : menuItemRepository.findByRestaurantId(restaurantId);
        return items.stream().map(MenuItemResponse::from).toList();
    }

    public MenuItemResponse getMenuItem(Long restaurantId, Long itemId) {
        return MenuItemResponse.from(findMenuItem(restaurantId, itemId));
    }

    @Transactional
    public MenuItemResponse addMenuItem(Long restaurantId, MenuItemRequest request, AuthenticatedUser currentUser) {
        Restaurant restaurant = findRestaurant(restaurantId);
        requireOwnerOrAdmin(restaurant, currentUser);
        MenuItem item = MenuItem.builder()
                .name(request.name())
                .description(request.description())
                .price(request.price())
                .category(request.category())
                .available(request.available() == null || request.available())
                .restaurant(restaurant)
                .build();
        return MenuItemResponse.from(menuItemRepository.save(item));
    }

    @Transactional
    public MenuItemResponse updateMenuItem(Long restaurantId, Long itemId, MenuItemRequest request,
                                           AuthenticatedUser currentUser) {
        MenuItem item = findMenuItem(restaurantId, itemId);
        requireOwnerOrAdmin(item.getRestaurant(), currentUser);
        item.setName(request.name());
        item.setDescription(request.description());
        item.setPrice(request.price());
        item.setCategory(request.category());
        if (request.available() != null) {
            item.setAvailable(request.available());
        }
        return MenuItemResponse.from(item);
    }

    /** Takes the item off the menu; it is not physically deleted. */
    @Transactional
    public void removeMenuItem(Long restaurantId, Long itemId, AuthenticatedUser currentUser) {
        MenuItem item = findMenuItem(restaurantId, itemId);
        requireOwnerOrAdmin(item.getRestaurant(), currentUser);
        item.setAvailable(false);
    }

    private Restaurant findRestaurant(Long id) {
        return restaurantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found with id " + id));
    }

    private MenuItem findMenuItem(Long restaurantId, Long itemId) {
        return menuItemRepository.findById(itemId)
                .filter(item -> item.getRestaurant().getId().equals(restaurantId))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Menu item " + itemId + " not found in restaurant " + restaurantId));
    }

    private void requireOwnerOrAdmin(Restaurant restaurant, AuthenticatedUser currentUser) {
        if (!currentUser.isAdmin() && !restaurant.getOwner().getId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the restaurant owner can modify this restaurant");
        }
    }
}
