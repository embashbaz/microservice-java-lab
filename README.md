# Food Delivery Platform: Microservices

A food delivery backend migrated from a Spring Boot **monolith** to **four independently deployable microservices**. Each service has its own PostgreSQL database, and they sit behind an API gateway. They find each other through Eureka, call each other through OpenFeign with Resilience4j circuit breakers, and coordinate asynchronously through RabbitMQ.

| | Monolith | Microservices |
|---|---|---|
| Place an order | **~1229 ms**: delivery creation and 3 notifications ran before the response | **27 ms**: the response is sent once the order is saved; the rest happens through events |
| Delivery service down | The whole app is affected | Orders still succeed; events wait in RabbitMQ |
| Scaling order processing | Scale everything | Scale `order-service` alone |

*(Fill in the microservices figure from `docker compose logs order-service | grep "placed in"`. See [docs/testing.md](docs/testing.md), T10.)*

---

## Architecture

```
Client (Browser / Postman)
        │
        ▼
API Gateway (:8080) ── JWT auth filter ── Rate limiter (Redis)
    │
    ├── /api/customers/**    →  customer-service   (:8081) →  customer_db
    ├── /api/restaurants/**  →  restaurant-service (:8082) →  restaurant_db
    ├── /api/orders/**       →  order-service      (:8083) →  order_db
    └── /api/deliveries/**   →  delivery-service   (:8084) →  delivery_db

Eureka Server (:8761) ── service registry
RabbitMQ      (:5672) ── food.events: OrderPlacedEvent · OrderCancelledEvent · DeliveryStatusUpdatedEvent
```

Full diagrams (system, place-order sequence, data ownership, startup order): **[docs/architecture.md](docs/architecture.md)**

| Document | Contents |
|---|---|
| [docs/architecture.md](docs/architecture.md) | Diagrams, services, data ownership, messaging topology, fault tolerance |
| [docs/api-contracts.md](docs/api-contracts.md) | Every endpoint, request and response formats, event contracts, changes from the monolith |
| [docs/decision-log.md](docs/decision-log.md) | Why each boundary and technology choice was made, and the trade-offs |
| [docs/testing.md](docs/testing.md) | How to run the Postman suite, plus the manual fault-tolerance test script |

## Tech stack

Java 21 · Spring Boot 3.5 · Spring Cloud 2025.0 (Netflix Eureka, Gateway, OpenFeign, CircuitBreaker/Resilience4j) · Spring Data JPA · Spring Security + JWT (jjwt) · Spring AMQP · PostgreSQL 16 · RabbitMQ 3.13 · Redis 7 · Docker / Docker Compose · Postman

---

## Run the whole system

### Prerequisites
- **Docker Desktop**, with at least **6 GB of memory** (Settings → Resources). The system runs 10 containers, 6 of them JVMs.
- Free ports: **8080, 8761, 15672, 5433**

### Start
```bash
cp .env.example .env              # then set your own values, especially JWT_SECRET
docker compose up -d --build      # first build takes a few minutes (Maven dependencies)
docker compose ps                 # wait until all 10 containers show (healthy), ~2 minutes
```

The containers start in this order, each step waiting for the previous one to be healthy:
`postgres, rabbitmq, redis` → `eureka-server` → `customer, restaurant, order, delivery` → `api-gateway`.

### URLs

| What | URL | Notes |
|---|---|---|
| **API (gateway)** | http://localhost:8080 | The only entry point for API calls |
| Eureka dashboard | http://localhost:8761 | Should list API-GATEWAY and the 4 services |
| RabbitMQ management | http://localhost:15672 | Login with `RABBITMQ_USER` / `RABBITMQ_PASSWORD` from `.env` |
| Gateway routes | http://localhost:8080/actuator/gateway/routes | |
| PostgreSQL | `localhost:5433` | For inspection, e.g. `docker exec -it fd-postgres psql -U postgres -d order_db` |

The business services have **no published ports**: they're reachable only through the gateway. To look inside one (e.g. circuit breaker states):
```bash
docker compose exec order-service curl -s localhost:8083/actuator/circuitbreakers
```

### Demo accounts

Seeded on first start. Every account's password is **`Password123!`**.

| Username | Role | Notes |
|---|---|---|
| `admin` | ADMIN | Can see and do everything |
| `alice`, `kofi` | CUSTOMER | Have a saved delivery address |
| `bob` | RESTAURANT_OWNER | Owns *Mama's Trattoria* and *Spice Route* (Accra) |
| `carol` | RESTAURANT_OWNER | Owns *Kumasi Grill House* (Kumasi) |
| `dave`, `erin` | DRIVER | Assigned to deliveries automatically |

### Try it
```bash
# 1. Log in
TOKEN=$(curl -s -X POST localhost:8080/api/customers/login \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","password":"Password123!"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

# 2. Place an order and keep its id
ORDER_ID=$(curl -s -X POST localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"restaurantId":1,"items":[{"menuItemId":1,"quantity":2}]}' | sed -E 's/^\{"id":([0-9]+).*/\1/')

# 3. A moment later, the delivery exists: created by OrderPlacedEvent
sleep 2
curl -s localhost:8080/api/deliveries/order/$ORDER_ID -H "Authorization: Bearer $TOKEN"
```

### Common commands
```bash
docker compose logs -f order-service             # follow one service
docker compose stop delivery-service             # fault-tolerance test
docker compose start delivery-service
docker compose up -d --build order-service       # rebuild one service after a code change
docker compose down                              # stop everything (data kept)
docker compose down -v                           # stop and DELETE all data (fresh seed next time)
```

---

## Tests

**Postman:** import `postman/food-delivery-microservices.postman_collection.json` and `postman/food-delivery.postman_environment.json`, then **Run collection**. It covers every endpoint through the gateway, the full event-driven order flow, cancellation, gateway security and rate limiting.

```bash
npx newman run postman/food-delivery-microservices.postman_collection.json \
  -e postman/food-delivery.postman_environment.json
```

**Fault tolerance:** stopping services, circuit breaker states, queued events and the dead letter queue are covered in the step-by-step script in [docs/testing.md](docs/testing.md).

---

## Develop a service locally (IntelliJ)

Run the infrastructure in Docker and the service you're working on in the IDE:
```bash
docker compose up -d postgres rabbitmq redis eureka-server
```
Then run the service's main class. Without the `docker` profile, it uses `application.yml`: `localhost:5433` for Postgres, `localhost:5672` for RabbitMQ, `localhost:8761` for Eureka. Stop that service's container first (`docker compose stop order-service`) so two copies don't register.

Each service's Swagger UI is then available at `http://localhost:<port>/swagger-ui.html`.

---

## Project structure

```
.
├── eureka-server/            Service registry (Spring Cloud Netflix Eureka)
├── api-gateway/              Spring Cloud Gateway: routing, JWT filter, rate limiter
├── customer-service/         Accounts (customers, owners, drivers, admins), login, JWT issuing
├── restaurant-service/       Restaurants and menus
├── order-service/            Orders; Feign → customer and restaurant; publishes order events
├── delivery-service/         Deliveries and drivers; consumes order events; publishes delivery status
├── food-delivery-monolith/   The original monolith, kept as the "before" reference
├── docker/postgres/init.sql  Creates the 4 databases
├── docker-compose.yml        The whole system
├── .env.example              Required environment variables
├── postman/                  End-to-end test collection + environment
├── docs/                     Architecture, API contracts, decision log, testing
└── pom.xml                   Aggregator for the IDE only; each service builds on its own
```

Every service has its own `pom.xml`, multi-stage `Dockerfile`, `.dockerignore`, `application.yml` (local) and `application-docker.yml` (container hostnames; secrets from environment variables).

## Configuration

| Variable | Used by | Purpose |
|---|---|---|
| `DB_USERNAME`, `DB_PASSWORD` | Postgres + 4 services | Database credentials |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | RabbitMQ, order and delivery services | Broker credentials |
| `JWT_SECRET` | customer-service (signs), gateway + all services (verify) | HMAC key, **at least 32 characters** |

In the `docker` profile these variables have **no defaults**: a service won't start if one is missing.
