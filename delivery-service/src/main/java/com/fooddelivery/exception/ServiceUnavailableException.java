package com.fooddelivery.exception;

/** Thrown when a service this one depends on cannot be reached. Mapped to HTTP 503. */
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String message) {
        super(message);
    }
}
