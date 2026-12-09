package com.fooddelivery.service;

import com.fooddelivery.dto.AuthResponse;
import com.fooddelivery.dto.CustomerResponse;
import com.fooddelivery.dto.LoginRequest;
import com.fooddelivery.dto.RegisterRequest;
import com.fooddelivery.dto.UpdateCustomerRequest;
import com.fooddelivery.exception.BadRequestException;
import com.fooddelivery.exception.ConflictException;
import com.fooddelivery.exception.InvalidCredentialsException;
import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.model.Customer;
import com.fooddelivery.model.Role;
import com.fooddelivery.repository.CustomerRepository;
import com.fooddelivery.security.AuthenticatedUser;
import com.fooddelivery.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (customerRepository.existsByUsername(request.username())) {
            throw new ConflictException("Username is already taken");
        }
        if (customerRepository.existsByEmail(request.email())) {
            throw new ConflictException("Email is already registered");
        }
        Role role = request.role() != null ? request.role() : Role.CUSTOMER;
        if (role == Role.ADMIN) {
            throw new BadRequestException("ADMIN accounts cannot be self-registered");
        }
        Customer customer = customerRepository.save(Customer.builder()
                .username(request.username())
                .email(request.email())
                .password(passwordEncoder.encode(request.password()))
                .firstName(request.firstName())
                .lastName(request.lastName())
                .phone(request.phone())
                .deliveryAddress(request.deliveryAddress())
                .city(request.city())
                .role(role)
                .build());
        return toAuthResponse(customer);
    }

    public AuthResponse login(LoginRequest request) {
        Customer customer = customerRepository.findByUsername(request.username())
                .filter(c -> passwordEncoder.matches(request.password(), c.getPassword()))
                .orElseThrow(() -> new InvalidCredentialsException("Invalid username or password"));
        return toAuthResponse(customer);
    }

    public CustomerResponse getById(Long id, AuthenticatedUser currentUser) {
        requireSelfOrAdmin(id, currentUser);
        return CustomerResponse.from(findCustomer(id));
    }

    public List<CustomerResponse> getAll() {
        return customerRepository.findAll().stream().map(CustomerResponse::from).toList();
    }

    @Transactional
    public CustomerResponse update(Long id, UpdateCustomerRequest request, AuthenticatedUser currentUser) {
        requireSelfOrAdmin(id, currentUser);
        Customer customer = findCustomer(id);
        if (!customer.getEmail().equalsIgnoreCase(request.email()) && customerRepository.existsByEmail(request.email())) {
            throw new ConflictException("Email is already registered");
        }
        customer.setEmail(request.email());
        customer.setFirstName(request.firstName());
        customer.setLastName(request.lastName());
        customer.setPhone(request.phone());
        customer.setDeliveryAddress(request.deliveryAddress());
        customer.setCity(request.city());
        return CustomerResponse.from(customer);
    }

    private Customer findCustomer(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id " + id));
    }

    private void requireSelfOrAdmin(Long id, AuthenticatedUser currentUser) {
        if (!currentUser.isAdmin() && !currentUser.id().equals(id)) {
            throw new AccessDeniedException("Not allowed to access another customer's profile");
        }
    }

    private AuthResponse toAuthResponse(Customer customer) {
        return new AuthResponse(jwtService.generateToken(customer), "Bearer", jwtService.getExpirationMs(),
                CustomerResponse.from(customer));
    }
}
