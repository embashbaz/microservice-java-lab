package com.fooddelivery.repository;

import com.fooddelivery.model.Delivery;
import com.fooddelivery.model.DeliveryStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByOrderId(Long orderId);

    List<Delivery> findByDriverIdOrderByCreatedAtDesc(Long driverId);

    List<Delivery> findByStatusOrderByCreatedAtDesc(DeliveryStatus status);

    long countByDriverIdAndStatusIn(Long driverId, Collection<DeliveryStatus> statuses);

    @Query("""
            select d from Delivery d
            join d.order o
            join o.customer c
            where c.id = :customerId
            order by d.createdAt desc
            """)
    List<Delivery> findByCustomerId(@Param("customerId") Long customerId);
}
