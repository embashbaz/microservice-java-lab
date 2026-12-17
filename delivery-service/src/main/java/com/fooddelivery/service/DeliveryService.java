package com.fooddelivery.service;

import com.fooddelivery.client.CustomerClient;
import com.fooddelivery.client.DriverDto;
import com.fooddelivery.client.OrderClient;
import com.fooddelivery.client.OrderDto;
import com.fooddelivery.dto.DeliveryResponse;
import com.fooddelivery.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.event.OrderPlacedEvent;
import com.fooddelivery.exception.BadRequestException;
import com.fooddelivery.exception.ConflictException;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.exception.ServiceUnavailableException;
import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;
import com.fooddelivery.model.Role;
import com.fooddelivery.repository.DeliveryRepository;
import com.fooddelivery.security.AuthenticatedUser;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeliveryService {

    private static final List<DeliveryStatus> ACTIVE_STATUSES =
            List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP);

    private final DeliveryRepository deliveryRepository;
    private final OrderClient orderClient;
    private final CustomerClient customerClient;

    private final ApplicationEventPublisher eventPublisher;

    /**
     * Creates the delivery for an order, fetching the order from order-service.
     * Until Phase 6 this is how deliveries get created (an admin calls it). After Phase 6 the
     * OrderPlacedEvent consumer creates deliveries automatically, and this endpoint stays as a
     * manual recovery tool, e.g. for an event that ended up in the dead letter queue.
     *
     * Methods that make remote calls are NOT_SUPPORTED: no database transaction is held open
     * while waiting on the network. repository.save() runs in its own short transaction.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DeliveryResponse createForOrder(Long orderId) {
        if (deliveryRepository.existsByOrderId(orderId)) {
            throw new ConflictException("A delivery already exists for order " + orderId);
        }
        OrderDto order = fetchOrder(orderId);
        if (order.isCancelled()) {
            throw new BadRequestException("Order " + orderId + " is cancelled");
        }

        Delivery delivery = Delivery.builder()
                .orderId(order.id())
                .customerId(order.customerId())
                .customerName(order.customerName())
                .restaurantOwnerId(order.restaurantOwnerId())
                .restaurantName(order.restaurantName())
                .orderTotal(order.totalAmount())
                .pickupAddress(order.pickupAddress())
                .deliveryAddress(order.deliveryAddress())
                .status(DeliveryStatus.PENDING)
                .build();

        findAvailableDriver().ifPresent(driver -> assign(delivery, driver));
        return DeliveryResponse.from(deliveryRepository.save(delivery));
    }

    /**
     * Called by the OrderCancelledEvent consumer in Phase 6.
     * Was deliveryService.cancelDeliveryForOrder(order) inside the monolith's cancel flow.
     */
    @Transactional
    public void cancelForOrder(Long orderId) {
        deliveryRepository.findByOrderId(orderId).ifPresent(delivery -> {
            if (delivery.getStatus() == DeliveryStatus.PICKED_UP || delivery.getStatus() == DeliveryStatus.DELIVERED) {
                log.warn("Order {} was cancelled but its delivery is already {}", orderId, delivery.getStatus());
                return;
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
                : deliveryRepository.findByCustomerIdOrderByCreatedAtDesc(currentUser.id());
        return deliveries.stream().map(DeliveryResponse::from).toList();
    }

    public List<DeliveryResponse> getAll(DeliveryStatus status) {
        List<Delivery> deliveries = status != null
                ? deliveryRepository.findByStatusOrderByCreatedAtDesc(status)
                : deliveryRepository.findAll();
        return deliveries.stream().map(DeliveryResponse::from).toList();
    }

    /**
     * Assigns a driver. Fetches the order from order-service first, so a driver is never sent
     * to pick up an order that was cancelled in the meantime.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DeliveryResponse assignDriver(Long deliveryId, Long driverId) {
        Delivery delivery = findDelivery(deliveryId);
        if (delivery.getStatus() != DeliveryStatus.PENDING && delivery.getStatus() != DeliveryStatus.ASSIGNED) {
            throw new BadRequestException("Cannot (re)assign a driver once delivery is " + delivery.getStatus());
        }
        OrderDto order = fetchOrder(delivery.getOrderId());
        if (order.isCancelled()) {
            delivery.setStatus(DeliveryStatus.CANCELLED);
            deliveryRepository.save(delivery);
            throw new BadRequestException("Order " + order.id() + " was cancelled; the delivery has been cancelled too");
        }
        DriverDto driver = fetchDriver(driverId);
        assign(delivery, driver);
        return DeliveryResponse.from(deliveryRepository.save(delivery));
    }

    @Transactional
    public DeliveryResponse updateStatus(Long deliveryId, DeliveryStatus newStatus, AuthenticatedUser currentUser) {
        Delivery delivery = findDelivery(deliveryId);
        boolean isAssignedDriver = delivery.getDriverId() != null && delivery.getDriverId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isAssignedDriver) {
            throw new AccessDeniedException("Only the assigned driver can update this delivery");
        }

        DeliveryStatus current = delivery.getStatus();
        if (current == DeliveryStatus.ASSIGNED && newStatus == DeliveryStatus.PICKED_UP) {
            delivery.setStatus(DeliveryStatus.PICKED_UP);
            delivery.setPickedUpAt(LocalDateTime.now());
        } else if (current == DeliveryStatus.PICKED_UP && newStatus == DeliveryStatus.DELIVERED) {
            delivery.setStatus(DeliveryStatus.DELIVERED);
            delivery.setDeliveredAt(LocalDateTime.now());
        } else {
            throw new BadRequestException("Invalid delivery status transition: " + current + " -> " + newStatus);
        }

        eventPublisher.publishEvent(new DeliveryStatusUpdatedEvent(
                delivery.getId(), delivery.getOrderId(), delivery.getCustomerId(),
                delivery.getStatus().name(), delivery.getDriverId(), Instant.now()));
        return DeliveryResponse.from(delivery);
    }

    // ---------------------------------------------------------------- remote calls

    private OrderDto fetchOrder(Long orderId) {
        try {
            return orderClient.getOrder(orderId);
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Order not found with id " + orderId);
        } catch (FeignException.Forbidden e) {
            throw new AccessDeniedException("Not allowed to read order " + orderId);
        } catch (FeignException e) {
            log.warn("order-service call failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Order service is unavailable. Please try again later.");
        }
    }

    private DriverDto fetchDriver(Long driverId) {
        try {
            return customerClient.getDriver(driverId);
        } catch (FeignException.NotFound e) {
            throw new ResourceNotFoundException("Driver not found with id " + driverId);
        } catch (FeignException e) {
            log.warn("customer-service call failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Customer service is unavailable. Please try again later.");
        }
    }

    /**
     * First driver with no delivery in progress. If customer-service is down we degrade gracefully:
     * the delivery is still created, as PENDING, and an admin can assign a driver later.
     */
    private Optional<DriverDto> findAvailableDriver() {
        List<DriverDto> drivers;
        try {
            drivers = customerClient.getDrivers();
        } catch (FeignException e) {
            log.warn("Could not load drivers from customer-service, delivery stays PENDING: {}", e.getMessage());
            return Optional.empty();
        }
        return drivers.stream()
                .filter(driver -> deliveryRepository.countByDriverIdAndStatusIn(driver.id(), ACTIVE_STATUSES) == 0)
                .findFirst();
    }

    // ---------------------------------------------------------------- helpers

    private void assign(Delivery delivery, DriverDto driver) {
        delivery.setDriverId(driver.id());
        delivery.setDriverName(driver.fullName());
        delivery.setDriverPhone(driver.phone());
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(LocalDateTime.now());
    }

    private Delivery findDelivery(Long id) {
        return deliveryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found with id " + id));
    }

    private void requireParticipant(Delivery delivery, AuthenticatedUser currentUser) {
        boolean isCustomer = delivery.getCustomerId().equals(currentUser.id());
        boolean isDriver = delivery.getDriverId() != null && delivery.getDriverId().equals(currentUser.id());
        boolean isRestaurantOwner = delivery.getRestaurantOwnerId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isCustomer && !isDriver && !isRestaurantOwner) {
            throw new AccessDeniedException("Not allowed to view this delivery");
        }
    }

    /**
     * Called by the OrderPlacedEvent consumer. Idempotent: if the event is delivered twice,
     * the second time finds the existing delivery and does nothing. (The unique constraint on
     * order_id is the last line of defence if two copies arrive at exactly the same time.)
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Optional<Delivery> createFromEvent(OrderPlacedEvent event) {
        if (deliveryRepository.existsByOrderId(event.orderId())) {
            log.info("Delivery for order #{} already exists, ignoring duplicate event", event.orderId());
            return Optional.empty();
        }
        Delivery delivery = Delivery.builder()
                .orderId(event.orderId())
                .customerId(event.customerId())
                .customerName(event.customerName())
                .restaurantOwnerId(event.restaurantOwnerId())
                .restaurantName(event.restaurantName())
                .orderTotal(event.totalAmount())
                .pickupAddress(event.pickupAddress())
                .deliveryAddress(event.deliveryAddress())
                .status(DeliveryStatus.PENDING)
                .build();
        findAvailableDriver().ifPresent(driver -> assign(delivery, driver));
        return Optional.of(deliveryRepository.save(delivery));
    }
}
