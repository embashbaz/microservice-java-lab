package com.fooddelivery.service;

import com.fooddelivery.dto.OrderItemRequest;
import com.fooddelivery.dto.OrderResponse;
import com.fooddelivery.dto.PlaceOrderRequest;
import com.fooddelivery.exception.BadRequestException;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.model.Customer;
import com.fooddelivery.model.MenuItem;
import com.fooddelivery.model.Order;
import com.fooddelivery.model.OrderItem;
import com.fooddelivery.model.OrderStatus;
import com.fooddelivery.model.Restaurant;
import com.fooddelivery.repository.CustomerRepository;
import com.fooddelivery.repository.MenuItemRepository;
import com.fooddelivery.repository.OrderRepository;
import com.fooddelivery.repository.RestaurantRepository;
import com.fooddelivery.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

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
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;
    private final DeliveryService deliveryService;
    private final NotificationService notificationService;

    @Transactional
    public OrderResponse placeOrder(PlaceOrderRequest request, AuthenticatedUser currentUser) {
        long start = System.currentTimeMillis();

        Customer customer = customerRepository.findById(currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id " + currentUser.id()));

        Restaurant restaurant = restaurantRepository.findById(request.restaurantId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Restaurant not found with id " + request.restaurantId()));
        if (!restaurant.isActive()) {
            throw new BadRequestException("Restaurant is currently not accepting orders");
        }

        String deliveryAddress = StringUtils.hasText(request.deliveryAddress())
                ? request.deliveryAddress()
                : customer.getDeliveryAddress();
        if (!StringUtils.hasText(deliveryAddress)) {
            throw new BadRequestException(
                    "No delivery address: provide one in the request or save one on your profile");
        }

        Order order = Order.builder()
                .customer(customer)
                .restaurant(restaurant)
                .status(OrderStatus.PLACED)
                .deliveryAddress(deliveryAddress)
                .specialInstructions(request.specialInstructions())
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest itemRequest : request.items()) {
            MenuItem menuItem = menuItemRepository.findById(itemRequest.menuItemId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Menu item not found with id " + itemRequest.menuItemId()));
            if (!menuItem.getRestaurant().getId().equals(restaurant.getId())) {
                throw new BadRequestException(
                        "Menu item " + menuItem.getId() + " does not belong to restaurant " + restaurant.getId());
            }
            if (!menuItem.isAvailable()) {
                throw new BadRequestException("Menu item '" + menuItem.getName() + "' is currently unavailable");
            }
            BigDecimal subtotal = menuItem.getPrice().multiply(BigDecimal.valueOf(itemRequest.quantity()));
            order.addItem(OrderItem.builder()
                    .menuItem(menuItem)
                    .quantity(itemRequest.quantity())
                    .unitPrice(menuItem.getPrice())
                    .subtotal(subtotal)
                    .build());
            total = total.add(subtotal);
        }
        order.setTotalAmount(total);

        Order saved = orderRepository.save(order);

        deliveryService.createDeliveryForOrder(saved);
        notificationService.sendOrderConfirmation(saved);
        notificationService.notifyRestaurantOfNewOrder(saved);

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
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found with id " + restaurantId));
        if (!currentUser.isAdmin() && !restaurant.getOwner().getId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the restaurant owner can view its orders");
        }
        return orderRepository.findByRestaurantIdOrderByCreatedAtDesc(restaurantId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    /** Every order placed at any restaurant owned by the current user. */
    public List<OrderResponse> getIncomingOrders(AuthenticatedUser currentUser) {
        return orderRepository.findByRestaurantOwnerId(currentUser.id()).stream()
                .map(OrderResponse::from)
                .toList();
    }

    /** Restaurant-side progress: PLACED -> CONFIRMED -> PREPARING -> READY_FOR_PICKUP. */
    @Transactional
    public OrderResponse updateStatus(Long id, OrderStatus newStatus, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        if (!currentUser.isAdmin() && !order.getRestaurant().getOwner().getId().equals(currentUser.id())) {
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
        notificationService.sendOrderStatusUpdate(order);
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse cancel(Long id, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        if (!currentUser.isAdmin() && !order.getCustomer().getId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the customer who placed the order can cancel it");
        }
        if (!CANCELLABLE_STATUSES.contains(order.getStatus())) {
            throw new BadRequestException("Order can no longer be cancelled (status: " + order.getStatus() + ")");
        }
        order.setStatus(OrderStatus.CANCELLED);
        deliveryService.cancelDeliveryForOrder(order);
        notificationService.sendOrderCancelled(order);
        return OrderResponse.from(order);
    }

    private Order findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + id));
    }

    private void requireParticipant(Order order, AuthenticatedUser currentUser) {
        boolean isCustomer = order.getCustomer().getId().equals(currentUser.id());
        boolean isRestaurantOwner = order.getRestaurant().getOwner().getId().equals(currentUser.id());
        boolean isDriver = order.getDelivery() != null && order.getDelivery().getDriver() != null
                && order.getDelivery().getDriver().getId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isCustomer && !isRestaurantOwner && !isDriver) {
            throw new AccessDeniedException("Not allowed to view this order");
        }
    }
}
