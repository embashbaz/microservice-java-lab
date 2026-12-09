package com.fooddelivery.repository;

import com.fooddelivery.model.Customer;
import com.fooddelivery.model.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    List<Customer> findByRole(Role role);
}
