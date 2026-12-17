package com.fooddelivery.repository;

import com.fooddelivery.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<Order> findByRestaurantIdOrderByCreatedAtDesc(Long restaurantId);

    /** Was a JPQL join orders -> restaurants -> customers in the monolith; now a single column. */
    List<Order> findByRestaurantOwnerIdOrderByCreatedAtDesc(Long restaurantOwnerId);
}
