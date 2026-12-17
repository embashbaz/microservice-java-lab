package com.fooddelivery.client;

import com.fooddelivery.exception.ResourceNotFoundException;
import com.fooddelivery.exception.ServiceUnavailableException;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;

/** Turns the reason a remote call failed into the exception our GlobalExceptionHandler expects. */
@Slf4j
final class RemoteFailures {

    private RemoteFailures() {
    }

    static RuntimeException translate(Throwable cause, String service, String notFoundMessage) {
        if (cause instanceof FeignException.NotFound) {
            return new ResourceNotFoundException(notFoundMessage);                       // → 404
        }
        if (cause instanceof FeignException.Forbidden) {
            return new AccessDeniedException("Not allowed to access this resource");     // → 403
        }
        if (cause instanceof CallNotPermittedException) {
            log.warn("Circuit breaker for {} is OPEN; not calling it", service);
            return new ServiceUnavailableException(
                    service + " is temporarily unavailable. Please try again in a few seconds.");  // → 503, instantly
        }
        log.warn("Call to {} failed: {}", service, cause.toString());
        return new ServiceUnavailableException(service + " is unavailable. Please try again later.");  // → 503
    }
}