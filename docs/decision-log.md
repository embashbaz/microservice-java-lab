# Migration decision log

This log records the decisions made while migrating the food delivery monolith to microservices. For each one: the **context**, the **decision**, the **alternatives** considered, and the **consequences**, including what was given up.

---

## A. Approach and service boundaries

### A1. Incremental extraction ("copy and prune") instead of a rewrite
- **Context:** The monolith was fully working, with tested business rules.
- **Decision:** Each business service was created by copying the monolith and deleting everything outside its domain. The remaining compile errors showed exactly where domains were coupled, and each one was resolved as an ID reference, a REST call or an event. This follows the spirit of the *strangler fig* pattern: move one domain at a time while keeping the system working.
- **Alternatives:** A from-scratch rewrite (big bang); a gateway routing unextracted paths to the running monolith (full strangler fig).
- **Consequences:** Business rules were kept verbatim, with low risk. The monolith stays in the repository as the "before" reference.

### A2. Four services, along the monolith's existing domains
- **Context:** The brief specifies Customer, Restaurant and Menu, Order, and Delivery and Notification.
- **Decision:** `customer-service`, `restaurant-service`, `order-service`, `delivery-service`. Customer and restaurant were extracted first because they have no outgoing dependencies (leaf domains).
- **Consequences:** Dependencies point one way: order depends on customer and restaurant, and delivery depends on order and customer.

### A3. Drivers stay in customer-service
- **Context:** In the monolith a driver is a `Customer` with `Role.DRIVER`, not a separate entity.
- **Decision:** customer-service owns every account (customers, owners, drivers, admins). delivery-service stores a `driverId` and reads drivers through internal endpoints.
- **Alternatives:** A separate driver service.
- **Consequences:** One identity store and one login. A driver-specific profile (vehicle, location) would be a reason to revisit this.

### A4. customer-service issues JWTs
- **Context:** Register and login lived in `CustomerController`.
- **Decision:** customer-service signs tokens. The gateway and every other service only verify them.
- **Consequences:** No separate auth service needed. All components share one HMAC secret (`JWT_SECRET`).

### A5. Notifications run inside the event consumers
- **Context:** The monolith's `NotificationService` was called synchronously, three times per order (about 1.2 s). The brief fixes the number of services at four.
- **Decision:** Notifications are sent by the event consumers, off the request path.
- **Alternatives:** A fifth notification service consuming the same events (the natural choice in a larger system).
- **Consequences:** The slow work no longer blocks users. Extracting a notification service later only means adding another queue bound to the same events.

---

## B. Data

### B1. Database per service, one PostgreSQL container
- **Decision:** Four databases (`customer_db`, `restaurant_db`, `order_db`, `delivery_db`), created by `docker/postgres/init.sql` in a single Postgres container. Each service is configured only with its own database's URL.
- **Alternatives:** One container per database.
- **Consequences:** Lighter for local development. Isolation holds because no service can query another's database. In production each database would be a separate instance.

### B2. Cross-service foreign keys become plain ID columns
- **Decision:** `Restaurant.owner` → `ownerId`, `Order.customer` / `Order.restaurant` → IDs, `OrderItem.menuItem` → `menuItemId`, `Delivery.order` / `Delivery.driver` → IDs. Relationships *inside* a service stay real foreign keys (`Order` → `OrderItem`, `Restaurant` → `MenuItem`).
- **Consequences:** The database no longer enforces referential integrity across services. The application does, by validating through REST before writing, or by trusting the JWT.

### B3. Copy the needed values when the event happens
- **Context:** Orders and deliveries need names and addresses from other services.
- **Decision:** order-service saves `customerName`, `restaurantName`, `restaurantOwnerId`, `pickupAddress`, `menuItemName` and `unitPrice` when the order is placed. delivery-service saves customer, restaurant and driver details.
- **Alternatives:** Call the owning service on every read.
- **Consequences:** Reads need no remote calls, and orders stay historically accurate: a receipt keeps the name and price at order time. The copies don't follow later changes, which is desired for orders.

### B4. `ownerName` dropped from restaurant responses
- **Context:** Restaurant browsing is the most frequent request in the app.
- **Decision:** Return only `ownerId`.
- **Alternatives:** Call customer-service for each restaurant (N calls, and browsing fails when customer-service is down); store a copy that goes stale.
- **Consequences:** Browsing depends on nothing else. This is a documented API change.

### B5. Seed data agrees through IDs
- **Decision:** customer-service seeds the 7 accounts in a fixed order, so bob = 4 and carol = 5. restaurant-service seeds restaurants with `ownerId` 4 and 5.
- **Consequences:** Works for demo data. Real data migration would need an ID-mapping step.

---

## C. Synchronous communication

### C1. OpenFeign clients, found through Eureka
- **Decision:** `@FeignClient(name = "<service-name>")`. Names are resolved by Eureka and the Spring Cloud load balancer, with no hardcoded URLs.
- **Consequences:** Services can move, change ports, or run several instances.

### C2. Each consumer owns its own DTOs
- **Decision:** Each calling service defines records with only the fields it needs (`RestaurantDto`, `OrderDto`, ...). Unknown JSON fields are ignored.
- **Alternatives:** A shared client or DTO library.
- **Consequences:** A provider can add fields without breaking consumers, and there's no shared jar forcing every service to redeploy together.

### C3. Small shared types are duplicated
- **Decision:** Each service has its own copy of the `Role` enum and of the event records.
- **Consequences:** A little duplication in exchange for independent deployability.

### C4. The end user's JWT is forwarded on Feign calls
- **Decision:** `AuthForwardingInterceptor` copies the incoming `Authorization` header onto outgoing calls.
- **Consequences:** Each service applies its own authorization to the real user. It doesn't work where there is no user (RabbitMQ consumers), see C6.

### C5. One menu call per order instead of one per item
- **Decision:** `placeOrder` fetches the restaurant's whole menu once and checks items against it.
- **Consequences:** A constant number of network calls, and the check that an item belongs to the restaurant comes free. Prices always come from restaurant-service, never from the client.

### C6. Internal endpoints for service-to-service calls without a user
- **Context:** The `OrderPlacedEvent` consumer needs the driver list but has no JWT.
- **Decision:** customer-service exposes `/internal/drivers` and `/internal/drivers/{id}` without token checks. They're protected by the network: the gateway has no route for `/internal/**`, and the service port isn't published.
- **Alternatives:** Service-to-service authentication (OAuth2 client credentials, mTLS).
- **Consequences:** Simple, and safe inside the Docker network. Production should add service authentication.

### C7. No database transaction is held during remote calls
- **Decision:** Methods that call other services (`placeOrder`, `createForOrder`, `assignDriver`) run with `Propagation.NOT_SUPPORTED`. `repository.save()` opens its own short transaction.
- **Consequences:** A slow dependency doesn't tie up database connections.

### C8. Restaurant creation trusts the JWT identity
- **Decision:** `ownerId = currentUser.id()` from the verified token, without calling customer-service.
- **Consequences:** One less dependency. The token already proves the user exists and has the role.

---

## D. Gateway and security

### D1. Spring Cloud Gateway (WebFlux) as the single entry point
- **Decision:** Routes `/api/customers/**`, `/api/restaurants/**`, `/api/orders/**` and `/api/deliveries/**` to `lb://<service>`. Uses Spring Cloud 2025.0 artifact and property names (`spring-cloud-starter-gateway-server-webflux`, `spring.cloud.gateway.server.webflux.*`).
- **Consequences:** Clients know one address. The gateway decides what's public by what it routes.

### D2. JWT checked at the gateway and again in each service
- **Decision:** A gateway `GlobalFilter` rejects missing or invalid tokens with `401`. The services keep their own JWT filters.
- **Consequences:** Defense in depth: bad requests are stopped early, and a service is still protected if something bypasses the gateway.

### D3. Identity forwarded as headers; client-sent identity headers stripped
- **Decision:** The gateway removes any incoming `X-User-Id`, `X-User-Role` and `X-Username`, then sets them from the verified token.
- **Consequences:** Clients can't spoof identity. The rate limiter keys on `X-User-Id`.

### D4. Redis-backed rate limiting on order placement, per user
- **Decision:** `RequestRateLimiter` on `POST /api/orders`: token bucket of 5, refilled at 1 per second, keyed by user (falling back to IP).
- **Alternatives:** In-memory limiting (each gateway instance would count separately); per-IP limiting (unfair to users sharing a network).
- **Consequences:** Limits hold across several gateway instances. Adds Redis. If Redis is down, the limiter lets requests through.

---

## E. Event-driven communication

### E1. One topic exchange, routing keys per event
- **Decision:** Exchange `food.events` with keys `order.placed`, `order.cancelled` and `delivery.status.updated`.
- **Consequences:** New consumers bind their own queue without changing publishers. Wildcards (`order.*`) are available.

### E2. Consumers own and declare their queues
- **Decision:** Queue names are prefixed with the consuming service (`delivery-service.order-placed`). Every service declares the exchange; declaring it twice is harmless.
- **Consequences:** Each consumer controls its own queue settings and DLQ.

### E3. Events carry the data consumers need
- **Decision:** `OrderPlacedEvent` includes customer, restaurant, addresses and total ("event-carried state transfer").
- **Consequences:** delivery-service creates deliveries without calling order-service back. Events are a contract, documented in the API contracts.

### E4. Publish after commit
- **Decision:** Services publish Spring application events. A `@TransactionalEventListener(AFTER_COMMIT, fallbackExecution = true)` relays them to RabbitMQ.
- **Consequences:** Consumers never hear about rolled-back changes. **Known gap:** if RabbitMQ is down at that moment, the event is logged and lost. The fix is the *transactional outbox* pattern, out of scope here.

### E5. Idempotent consumers
- **Context:** RabbitMQ delivers at least once.
- **Decision:** `createFromEvent` skips orders that already have a delivery (backed by a unique constraint on `order_id`). `applyDeliveryStatus` only moves an order forward.
- **Consequences:** Duplicates and redeliveries are harmless.

### E6. Retries, then a dead letter queue
- **Decision:** 3 attempts with backoff (1 s, then 2 s), `default-requeue-rejected: false`, and a dead letter exchange `food.events.dlx` routing to `<queue>.dlq`.
- **Consequences:** A broken message never blocks its queue or loops forever. Failed messages can be inspected and replayed in the RabbitMQ UI. `POST /api/deliveries/order/{orderId}` stays as a manual recovery tool.

### E7. Order and delivery statuses kept in sync through events
- **Context:** In the monolith, `DeliveryService` wrote directly to the orders table.
- **Decision:** delivery-service publishes `DeliveryStatusUpdatedEvent`, and order-service updates its own order.
- **Consequences:** Each service writes only its own data. The order status is *eventually* consistent: it changes about a second after the delivery.

---

## F. Fault tolerance

### F1. A Resilience4j circuit breaker on every Feign method
- **Decision:** `spring.cloud.openfeign.circuitbreaker.enabled=true` with a shared default: last 10 calls, at least 5, 50% failure rate → OPEN for 10 s, then 3 test calls in HALF_OPEN.
- **Consequences:** A dead dependency fails fast instead of tying up threads (no cascading failure). States are visible at `/actuator/circuitbreakers` and `/actuator/health`.

### F2. 4xx responses don't count as failures
- **Decision:** `ignore-exceptions: feign.FeignException$FeignClientException`.
- **Consequences:** A "not found" from a healthy service can't open the circuit.

### F3. Fallback factories: a safe default where possible, a clear 503 otherwise
- **Decision:** `getDrivers` returns an empty list, so the delivery is created as `PENDING`. All other calls throw `ServiceUnavailableException` (503 with a clear message), or a 404 when the cause was a 404.
- **Consequences:** Graceful degradation, with no stack traces or long hangs for users.

### F4. Time limiter aligned with the Feign timeouts
- **Decision:** Connect 2 s, read 5 s, `timelimiter.timeout-duration: 5s` (the default 1 s would cancel slow but valid calls).

### F5. Orders never depend on delivery-service being up
- **Consequences:** Order placement has no synchronous call to delivery-service. With delivery-service stopped, orders still succeed and their events wait in a durable queue.

---

## G. Containers and deployment

### G1. Multi-stage Dockerfiles
- **Decision:** Build in `maven:3.9-eclipse-temurin-21`, run on `eclipse-temurin:21-jre` as a non-root user. `pom.xml` is copied before `src` for layer caching. `-XX:MaxRAMPercentage=75`.
- **Consequences:** Small runtime images with no build tools or source code inside, and fast rebuilds after code changes.

### G2. A `docker` Spring profile for container settings; secrets from the environment
- **Decision:** `application-docker.yml` overrides only hostnames (`postgres`, `rabbitmq`, `redis`, `eureka-server`). Credentials and `JWT_SECRET` come from environment variables with **no defaults** in that profile, supplied by `.env`, which is git-ignored.
- **Consequences:** A missing secret stops the service at startup instead of falling back to a development value.

### G3. Eureka registration by IP inside Docker
- **Decision:** `eureka.instance.prefer-ip-address: true`.
- **Consequences:** Container hostnames are random IDs that other containers can't resolve. Registering by IP fixes Feign and gateway routing.

### G4. Health checks use liveness, and startup follows health
- **Decision:** Containers are checked with `/actuator/health/liveness`. Startup order: infrastructure → Eureka → services → gateway, each waiting for `service_healthy`. Business services don't wait on each other.
- **Consequences:** An open circuit breaker doesn't mark a container unhealthy. Services must tolerate peers that are late, which Eureka and the circuit breakers ensure.

### G5. Only the gateway is exposed
- **Decision:** No published ports for the business services. Published: gateway 8080, Eureka dashboard 8761, RabbitMQ UI 15672, Postgres 5433 (for inspection only).
- **Consequences:** The gateway is the only way in, and `/internal/**` is unreachable from outside.

### G6. Root aggregator `pom.xml` for the IDE only
- **Decision:** The root pom lists the modules so the IDE imports everything at once. Services don't inherit from it.
- **Consequences:** Each service still builds on its own (`cd <service> && mvn package`), which the Dockerfiles rely on.

### G7. Eureka self-preservation off in development
- **Decision:** `enable-self-preservation: false`.
- **Consequences:** Stopped services disappear from the registry quickly during development. It would stay **on** in production, where it protects against network partitions.

---

## Future improvements

- **Transactional outbox** for guaranteed event publishing (E4).
- **Service-to-service authentication** for `/internal/**` (C6).
- **A notification service** as a fifth consumer of the existing events (A5).
- **Contract tests** (e.g. Spring Cloud Contract) so consumer DTOs and providers can't drift apart.
- **Distributed tracing** (Micrometer Tracing + Zipkin) to follow one request across services.
- **Centralized configuration** (Spring Cloud Config) instead of per-service YAML.
