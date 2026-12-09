package com.fooddelivery.repository;

import com.fooddelivery.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<Order> findByRestaurantIdOrderByCreatedAtDesc(Long restaurantId);

    @Query("""
            select o from Order o
            join o.restaurant r
            join r.owner owner
            where owner.id = :ownerId
            order by o.createdAt desc
            """)
    List<Order> findByRestaurantOwnerId(@Param("ownerId") Long ownerId);
}
