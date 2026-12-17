package com.fooddelivery.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
public class CustomerClientFallbackFactory implements FallbackFactory<CustomerClient> {

    @Override
    public CustomerClient create(Throwable cause) {
        return new CustomerClient() {

            /** Safe default: no drivers known right now. The delivery is created as PENDING. */
            @Override
            public List<DriverDto> getDrivers() {
                log.warn("Driver list unavailable ({}); delivery will stay PENDING", cause.toString());
                return List.of();
            }

            @Override
            public DriverDto getDriver(Long id) {
                throw RemoteFailures.translate(cause, "Customer service", "Driver not found with id " + id);
            }
        };
    }
}