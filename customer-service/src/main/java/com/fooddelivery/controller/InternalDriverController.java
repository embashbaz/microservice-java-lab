package com.fooddelivery.controller;

import com.fooddelivery.dto.DriverResponse;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.model.Role;
import com.fooddelivery.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Service-to-service only: used by delivery-service. Not routed by the API gateway. */
@RestController
@RequestMapping("/internal/drivers")
@RequiredArgsConstructor
public class InternalDriverController {

    private final CustomerRepository customerRepository;

    @GetMapping
    public List<DriverResponse> getDrivers() {
        return customerRepository.findByRole(Role.DRIVER).stream()
                .map(DriverResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public DriverResponse getDriver(@PathVariable Long id) {
        return customerRepository.findById(id)
                .filter(c -> c.getRole() == Role.DRIVER)
                .map(DriverResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Driver not found with id " + id));
    }
}