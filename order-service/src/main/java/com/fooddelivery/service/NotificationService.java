package com.fooddelivery.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Stand-in for an email / SMS / push provider. Now only ever called from event consumers. */
@Slf4j
@Service
public class NotificationService {

    private final long simulatedDelayMs;

    public NotificationService(@Value("${app.notification.simulated-delay-ms:0}") long simulatedDelayMs) {
        this.simulatedDelayMs = simulatedDelayMs;
    }

    public void send(String recipient, String message) {
        if (simulatedDelayMs > 0) {
            try {
                Thread.sleep(simulatedDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        log.info("[NOTIFICATION] to={} :: {}", recipient, message);
    }
}