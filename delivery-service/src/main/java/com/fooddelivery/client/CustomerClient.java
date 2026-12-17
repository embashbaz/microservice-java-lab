package com.fooddelivery.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * Internal driver endpoints of customer-service. They are "/internal/**" rather than "/api/**"
 * because they are called service-to-service, sometimes with no end user (Phase 6: a RabbitMQ
 * consumer has no JWT). The API gateway does not route /internal/**, so clients cannot reach them.
 */
@FeignClient(name = "customer-service", fallbackFactory = CustomerClientFallbackFactory.class)
public interface CustomerClient {

    @GetMapping("/internal/drivers")
    List<DriverDto> getDrivers();

    @GetMapping("/internal/drivers/{id}")
    DriverDto getDriver(@PathVariable("id") Long id);
}
