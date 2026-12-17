package com.fooddelivery.service;

import com.fooddelivery.client.CustomerClient;
import com.fooddelivery.client.CustomerDto;
import com.fooddelivery.client.MenuItemDto;
import com.fooddelivery.client.RestaurantClient;
import com.fooddelivery.client.RestaurantDto;
import com.fooddelivery.dto.OrderItemRequest;
import com.fooddelivery.dto.OrderResponse;
import com.fooddelivery.dto.PlaceOrderRequest;
import com.fooddelivery.event.OrderCancelledEvent;
import com.fooddelivery.event.OrderPlacedEvent;
import com.fooddelivery.exception.BadRequestException;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.exception.ServiceUnavailableException;
import com.fooddelivery.model.Order;
import com.fooddelivery.model.OrderItem;
import com.fooddelivery.model.OrderStatus;
import com.fooddelivery.repository.OrderRepository;
import com.fooddelivery.security.AuthenticatedUser;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private static final Set<OrderStatus> RESTAURANT_STATUSES =
            EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.READY_FOR_PICKUP);
    private static final Set<OrderStatus> CANCELLABLE_STATUSES =
            EnumSet.of(OrderStatus.PLACED, OrderStatus.CONFIRMED);

    private final OrderRepository orderRepository;
    private final CustomerClient customerClient;
    private final RestaurantClient restaurantClient;

    private final ApplicationEventPublisher eventPublisher;

    /**
     * Not @Transactional on purpose: the three remote calls happen first, without holding a
     * database connection open while we wait on the network. repository.save() runs in its own
     * transaction and saves the order and its items together (cascade).
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderResponse placeOrder(PlaceOrderRequest request, AuthenticatedUser currentUser) {
        long start = System.currentTimeMillis();

        // 1. Remote: validate the customer (was customerRepository.findById)
        CustomerDto customer = fetchCustomer(currentUser.id());

        // 2. Remote: validate the restaurant (was restaurantRepository.findById)
        RestaurantDto restaurant = fetchRestaurant(request.restaurantId());
        if (!restaurant.active()) {
            throw new BadRequestException("Restaurant is currently not accepting orders");
        }

        String deliveryAddress = StringUtils.hasText(request.deliveryAddress())
                ? request.deliveryAddress()
                : customer.deliveryAddress();
        if (!StringUtils.hasText(deliveryAddress)) {
            throw new BadRequestException(
                    "No delivery address: provide one in the request or save one on your profile");
        }

        // 3. Remote: ONE call for the whole menu instead of one call per item.
        //    An item missing from this map does not belong to this restaurant.
        Map<Long, MenuItemDto> menu = fetchMenu(restaurant.id()).stream()
                .collect(Collectors.toMap(MenuItemDto::id, Function.identity()));

        Order order = Order.builder()
                .customerId(customer.id())
                .customerName(customer.fullName())
                .restaurantId(restaurant.id())
                .restaurantName(restaurant.name())
                .restaurantOwnerId(restaurant.ownerId())
                .pickupAddress(restaurant.address() + ", " + restaurant.city())
                .status(OrderStatus.PLACED)
                .deliveryAddress(deliveryAddress)
                .specialInstructions(request.specialInstructions())
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest itemRequest : request.items()) {
            MenuItemDto menuItem = menu.get(itemRequest.menuItemId());
            if (menuItem == null) {
                throw new BadRequestException("Menu item " + itemRequest.menuItemId()
                        + " does not belong to restaurant " + restaurant.id());
            }
            if (!menuItem.available()) {
                throw new BadRequestException("Menu item '" + menuItem.name() + "' is currently unavailable");
            }
            // The price always comes from restaurant-service, never from the client.
            BigDecimal subtotal = menuItem.price().multiply(BigDecimal.valueOf(itemRequest.quantity()));
            order.addItem(OrderItem.builder()
                    .menuItemId(menuItem.id())
                    .menuItemName(menuItem.name())
                    .quantity(itemRequest.quantity())
                    .unitPrice(menuItem.price())
                    .subtotal(subtotal)
                    .build());
            total = total.add(subtotal);
        }
        order.setTotalAmount(total);

        Order saved = orderRepository.save(order);

        eventPublisher.publishEvent(new OrderPlacedEvent(
                saved.getId(), saved.getCustomerId(), saved.getCustomerName(),
                saved.getRestaurantId(), saved.getRestaurantName(), saved.getRestaurantOwnerId(),
                saved.getPickupAddress(), saved.getDeliveryAddress(), saved.getTotalAmount(),
                saved.getItems().size(), Instant.now()));

        log.info("Order #{} placed in {} ms", saved.getId(), System.currentTimeMillis() - start);
        return OrderResponse.from(saved);
    }

    public OrderResponse getById(Long id, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        requireParticipant(order, currentUser);
        return OrderResponse.from(order);
    }

    public List<OrderResponse> getMyOrders(AuthenticatedUser currentUser) {
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(currentUser.id()).stream()
                .map(OrderResponse::from)
                .toList();
    }

    public List<OrderResponse> getOrdersForRestaurant(Long restaurantId, AuthenticatedUser currentUser) {
        // Remote call: the restaurant may have no orders yet, so ask restaurant-service who owns it.
        RestaurantDto restaurant = fetchRestaurant(restaurantId);
        if (!currentUser.isAdmin() && !restaurant.ownerId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the restaurant owner can view its orders");
        }
        return orderRepository.findByRestaurantIdOrderByCreatedAtDesc(restaurantId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    /** Every order placed at any restaurant owned by the current user. */
    public List<OrderResponse> getIncomingOrders(AuthenticatedUser currentUser) {
        return orderRepository.findByRestaurantOwnerIdOrderByCreatedAtDesc(currentUser.id()).stream()
                .map(OrderResponse::from)
                .toList();
    }

    /** Restaurant-side progress: PLACED -> CONFIRMED -> PREPARING -> READY_FOR_PICKUP. */
    @Transactional
    public OrderResponse updateStatus(Long id, OrderStatus newStatus, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        if (!currentUser.isAdmin() && !order.getRestaurantOwnerId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the restaurant owner can update this order");
        }
        if (!RESTAURANT_STATUSES.contains(newStatus)) {
            throw new BadRequestException("Status " + newStatus + " cannot be set here. Allowed: " + RESTAURANT_STATUSES
                    + ". Use the cancel endpoint to cancel; delivery statuses are driven by the delivery.");
        }
        OrderStatus current = order.getStatus();
        if (current.ordinal() >= OrderStatus.OUT_FOR_DELIVERY.ordinal() || newStatus.ordinal() <= current.ordinal()) {
            throw new BadRequestException("Invalid order status transition: " + current + " -> " + newStatus);
        }
        order.setStatus(newStatus);
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse cancel(Long id, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        if (!currentUser.isAdmin() && !order.getCustomerId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the customer who placed the order can cancel it");
        }
        if (!CANCELLABLE_STATUSES.contains(order.getStatus())) {
            throw new BadRequestException("Order can no longer be cancelled (status: " + order.getStatus() + ")");
        }
        order.setStatus(OrderStatus.CANCELLED);
        eventPublisher.publishEvent(new OrderCancelledEvent(
                order.getId(), order.getCustomerId(), order.getRestaurantOwnerId(), Instant.now()));
        return OrderResponse.from(order);
    }

    // ---------------------------------------------------------------- remote calls

    private CustomerDto fetchCustomer(Long id) {
        try {
            return customerClient.getCustomer(id);
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Customer not found with id " + id);
        } catch (FeignException e) {
            log.warn("customer-service call failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Customer service is unavailable. Please try again later.");
        }
    }

    private RestaurantDto fetchRestaurant(Long id) {
        try {
            return restaurantClient.getRestaurant(id);
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Restaurant not found with id " + id);
        } catch (FeignException e) {
            log.warn("restaurant-service call failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Restaurant service is unavailable. Please try again later.");
        }
    }

    private List<MenuItemDto> fetchMenu(Long restaurantId) {
        try {
            return restaurantClient.getMenu(restaurantId);
        } catch (FeignException e) {
            log.warn("restaurant-service call failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Restaurant service is unavailable. Please try again later.");
        }
    }

    // ---------------------------------------------------------------- helpers

    private Order findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + id));
    }

    /**
     * Customer, restaurant owner or admin. Drivers no longer read orders here: everything a driver
     * needs is on the delivery (GET /api/deliveries/...), which lives in delivery-service.
     */
    private void requireParticipant(Order order, AuthenticatedUser currentUser) {
        boolean isCustomer = order.getCustomerId().equals(currentUser.id());
        boolean isRestaurantOwner = order.getRestaurantOwnerId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isCustomer && !isRestaurantOwner) {
            throw new AccessDeniedException("Not allowed to view this order");
        }
    }

    /**
     * Keeps the order in step with its delivery. The monolith's DeliveryService wrote to the
     * orders table directly; now order-service updates its own data when it hears the event.
     * Idempotent: a duplicate or out-of-date event changes nothing.
     */
    @Transactional
    public void applyDeliveryStatus(Long orderId, String deliveryStatus) {
        Order order = findOrder(orderId);   // unknown order -> exception -> retries -> DLQ
        OrderStatus target = switch (deliveryStatus) {
            case "PICKED_UP" -> OrderStatus.OUT_FOR_DELIVERY;
            case "DELIVERED" -> OrderStatus.DELIVERED;
            default -> null;
        };
        if (target == null || order.getStatus() == OrderStatus.CANCELLED
                || order.getStatus().ordinal() >= target.ordinal()) {
            log.info("Ignoring delivery status {} for order #{} (order is {})",
                    deliveryStatus, orderId, order.getStatus());
            return;
        }
        order.setStatus(target);
    }
}
