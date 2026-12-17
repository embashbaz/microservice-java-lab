package com.fooddelivery.api_gateway.config;

import com.fooddelivery.api_gateway.security.JwtAuthenticationFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

@Configuration
public class RateLimiterConfig {

    /**
     * One bucket per logged-in user (X-User-Id is set by JwtAuthenticationFilter, which runs first).
     * Falls back to the client IP for anonymous requests.
     */
    @Bean
    public KeyResolver userKeyResolver() {
        return exchange -> {
            String userId = exchange.getRequest().getHeaders().getFirst(JwtAuthenticationFilter.USER_ID);
            if (userId != null) {
                return Mono.just("user:" + userId);
            }
            InetSocketAddress address = exchange.getRequest().getRemoteAddress();
            return Mono.just("ip:" + (address != null ? address.getAddress().getHostAddress() : "unknown"));
        };
    }
}