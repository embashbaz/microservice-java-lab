package com.fooddelivery.repository;

import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByOrderId(Long orderId);

    boolean existsByOrderId(Long orderId);

    List<Delivery> findByDriverIdOrderByCreatedAtDesc(Long driverId);

    List<Delivery> findByStatusOrderByCreatedAtDesc(DeliveryStatus status);

    long countByDriverIdAndStatusIn(Long driverId, Collection<DeliveryStatus> statuses);

    /** Was a JPQL join deliveries -> orders -> customers in the monolith; now a single column. */
    List<Delivery> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
