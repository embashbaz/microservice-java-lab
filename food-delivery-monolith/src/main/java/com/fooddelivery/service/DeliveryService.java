package com.fooddelivery.service;

import com.fooddelivery.dto.DeliveryResponse;
import com.fooddelivery.exception.BadRequestException;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.model.Customer;
import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;
import com.fooddelivery.model.Order;
import com.fooddelivery.model.OrderStatus;
import com.fooddelivery.model.Restaurant;
import com.fooddelivery.model.Role;
import com.fooddelivery.repository.CustomerRepository;
import com.fooddelivery.repository.DeliveryRepository;
import com.fooddelivery.repository.OrderRepository;
import com.fooddelivery.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeliveryService {

    private static final List<DeliveryStatus> ACTIVE_STATUSES =
            List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP);

    private final DeliveryRepository deliveryRepository;
    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final NotificationService notificationService;

    @Transactional
    public Delivery createDeliveryForOrder(Order order) {
        Restaurant restaurant = order.getRestaurant();
        Delivery delivery = Delivery.builder()
                .order(order)
                .status(DeliveryStatus.PENDING)
                .pickupAddress(restaurant.getAddress() + ", " + restaurant.getCity())
                .deliveryAddress(order.getDeliveryAddress())
                .build();

        findAvailableDriver().ifPresent(driver -> assign(delivery, driver));

        Delivery saved = deliveryRepository.save(delivery);
        order.setDelivery(saved);
        if (saved.getDriver() != null) {
            notificationService.notifyDriverAssigned(saved);
        }
        return saved;
    }

    @Transactional
    public void cancelDeliveryForOrder(Order order) {
        deliveryRepository.findByOrderId(order.getId()).ifPresent(delivery -> {
            if (delivery.getStatus() == DeliveryStatus.PICKED_UP || delivery.getStatus() == DeliveryStatus.DELIVERED) {
                throw new BadRequestException("Order is already on its way and can no longer be cancelled");
            }
            delivery.setStatus(DeliveryStatus.CANCELLED);
        });
    }

    public DeliveryResponse getById(Long id, AuthenticatedUser currentUser) {
        Delivery delivery = findDelivery(id);
        requireParticipant(delivery, currentUser);
        return DeliveryResponse.from(delivery);
    }

    public DeliveryResponse getByOrderId(Long orderId, AuthenticatedUser currentUser) {
        Delivery delivery = deliveryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No delivery found for order " + orderId));
        requireParticipant(delivery, currentUser);
        return DeliveryResponse.from(delivery);
    }

    /** Drivers see the deliveries assigned to them; everyone else sees deliveries of their own orders. */
    public List<DeliveryResponse> getMine(AuthenticatedUser currentUser) {
        List<Delivery> deliveries = currentUser.role() == Role.DRIVER
                ? deliveryRepository.findByDriverIdOrderByCreatedAtDesc(currentUser.id())
                : deliveryRepository.findByCustomerId(currentUser.id());
        return deliveries.stream().map(DeliveryResponse::from).toList();
    }

    public List<DeliveryResponse> getAll(DeliveryStatus status) {
        List<Delivery> deliveries = status != null
                ? deliveryRepository.findByStatusOrderByCreatedAtDesc(status)
                : deliveryRepository.findAll();
        return deliveries.stream().map(DeliveryResponse::from).toList();
    }

    @Transactional
    public DeliveryResponse assignDriver(Long deliveryId, Long driverId) {
        Delivery delivery = findDelivery(deliveryId);
        if (delivery.getStatus() != DeliveryStatus.PENDING && delivery.getStatus() != DeliveryStatus.ASSIGNED) {
            throw new BadRequestException("Cannot (re)assign a driver once delivery is " + delivery.getStatus());
        }
        Customer driver = customerRepository.findById(driverId)
                .filter(c -> c.getRole() == Role.DRIVER)
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found with id " + driverId));
        assign(delivery, driver);
        notificationService.notifyDriverAssigned(delivery);
        return DeliveryResponse.from(delivery);
    }

    @Transactional
    public DeliveryResponse updateStatus(Long deliveryId, DeliveryStatus newStatus, AuthenticatedUser currentUser) {
        Delivery delivery = findDelivery(deliveryId);
        boolean isAssignedDriver = delivery.getDriver() != null && delivery.getDriver().getId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isAssignedDriver) {
            throw new AccessDeniedException("Only the assigned driver can update this delivery");
        }

        Order order = delivery.getOrder();
        DeliveryStatus current = delivery.getStatus();

        if (current == DeliveryStatus.ASSIGNED && newStatus == DeliveryStatus.PICKED_UP) {
            delivery.setStatus(DeliveryStatus.PICKED_UP);
            delivery.setPickedUpAt(LocalDateTime.now());
            order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
        } else if (current == DeliveryStatus.PICKED_UP && newStatus == DeliveryStatus.DELIVERED) {
            delivery.setStatus(DeliveryStatus.DELIVERED);
            delivery.setDeliveredAt(LocalDateTime.now());
            order.setStatus(OrderStatus.DELIVERED);
        } else {
            throw new BadRequestException("Invalid delivery status transition: " + current + " -> " + newStatus);
        }
        orderRepository.save(order);

        notificationService.sendDeliveryStatusUpdate(delivery);
        return DeliveryResponse.from(delivery);
    }

    private void assign(Delivery delivery, Customer driver) {
        delivery.setDriver(driver);
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(LocalDateTime.now());
    }

    /** First driver account that has no delivery in progress. */
    private Optional<Customer> findAvailableDriver() {
        return customerRepository.findByRole(Role.DRIVER).stream()
                .filter(driver -> deliveryRepository.countByDriverIdAndStatusIn(driver.getId(), ACTIVE_STATUSES) == 0)
                .findFirst();
    }

    private Delivery findDelivery(Long id) {
        return deliveryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found with id " + id));
    }

    private void requireParticipant(Delivery delivery, AuthenticatedUser currentUser) {
        Order order = delivery.getOrder();
        boolean isCustomer = order.getCustomer().getId().equals(currentUser.id());
        boolean isDriver = delivery.getDriver() != null && delivery.getDriver().getId().equals(currentUser.id());
        boolean isRestaurantOwner = order.getRestaurant().getOwner().getId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isCustomer && !isDriver && !isRestaurantOwner) {
            throw new AccessDeniedException("Not allowed to view this delivery");
        }
    }
}
