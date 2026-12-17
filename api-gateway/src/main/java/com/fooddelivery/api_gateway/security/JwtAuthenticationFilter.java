package com.fooddelivery.api_gateway.security;

import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLE = "X-User-Role";
    public static final String USERNAME = "X-Username";
    private static final String BEARER = "Bearer ";

    /** Requests that need no token. Everything else does. */
    private static final List<PublicEndpoint> PUBLIC_ENDPOINTS = List.of(
            new PublicEndpoint(HttpMethod.POST, "/api/customers/register"),
            new PublicEndpoint(HttpMethod.POST, "/api/customers/login"),
            new PublicEndpoint(HttpMethod.GET, "/api/restaurants/**"),
            new PublicEndpoint(null, "/actuator/**"));

    private final JwtValidator jwtValidator;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();

        // 1. Never trust identity headers sent by the client: remove them.
        ServerHttpRequest.Builder forwarded = request.mutate()
                .headers(h -> { h.remove(USER_ID); h.remove(USER_ROLE); h.remove(USERNAME); });

        // 2. Public endpoint? Let it through without a token.
        if (isPublic(request)) {
            return chain.filter(exchange.mutate().request(forwarded.build()).build());
        }

        // 3. Everything else needs a valid Bearer token.
        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER)) {
            return reject(exchange, "Authentication is required. Send a valid Bearer token.");
        }
        Optional<JwtValidator.GatewayUser> user = jwtValidator.validate(header.substring(BEARER.length()));
        if (user.isEmpty()) {
            return reject(exchange, "Invalid or expired token");
        }

        // 4. Valid: pass the identity downstream as headers. The Authorization header goes along too.
        forwarded.header(USER_ID, String.valueOf(user.get().id()))
                .header(USER_ROLE, user.get().role())
                .header(USERNAME, user.get().username());
        return chain.filter(exchange.mutate().request(forwarded.build()).build());
    }

    /** Runs before the routing filters and the rate limiter, which reads X-User-Id. */
    @Override
    public int getOrder() {
        return -1;
    }

    private boolean isPublic(ServerHttpRequest request) {
        return PUBLIC_ENDPOINTS.stream().anyMatch(e ->
                (e.method() == null || e.method().equals(request.getMethod()))
                        && e.pattern().matches(request.getPath().pathWithinApplication()));
    }

    /** 401 with the same JSON shape as the services' ErrorResponse. */
    private Mono<Void> reject(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"timestamp":"%s","status":401,"error":"Unauthorized","message":"%s","path":"%s"}"""
                .formatted(Instant.now(), message, exchange.getRequest().getPath().value());
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
    }

    private record PublicEndpoint(HttpMethod method, PathPattern pattern) {
        PublicEndpoint(HttpMethod method, String path) {
            this(method, PathPatternParser.defaultInstance.parse(path));
        }
    }
}
