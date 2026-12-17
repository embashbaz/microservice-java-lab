# Architecture

The food delivery platform was migrated from a single Spring Boot monolith with a single database to **four independently deployable microservices**. Each service has its own PostgreSQL database. They sit behind an API gateway, find each other through Eureka, and coordinate through RabbitMQ events.

## System overview

### Routing and data

```mermaid
flowchart TB
    client["Client<br/>(Browser / Postman)"]
    gw["API Gateway :8080<br/>JWT filter · rate limiter · routing"]
    redis[("Redis<br/>rate-limit buckets")]
    eureka["Eureka Server :8761<br/>every service registers here"]

    cs["customer-service :8081"]
    rs["restaurant-service :8082"]
    os["order-service :8083"]
    ds["delivery-service :8084"]

    cdb[("customer_db")]
    rdb[("restaurant_db")]
    odb[("order_db")]
    ddb[("delivery_db")]

    client -->|"/api/**"| gw
    gw --- redis
    gw -.->|"where is order-service?"| eureka
    gw -->|"/api/customers/**"| cs
    gw -->|"/api/restaurants/**"| rs
    gw -->|"/api/orders/**"| os
    gw -->|"/api/deliveries/**"| ds
    cs --> cdb
    rs --> rdb
    os --> odb
    ds --> ddb
```

The gateway routes each path prefix to `lb://<service-name>`, asks Eureka for that service's instances, and load-balances across them. Each service reads and writes **only its own database**. The four databases run in one PostgreSQL container.

### Service-to-service communication

```mermaid
flowchart LR
    cs["customer-service"]
    rs["restaurant-service"]
    os["order-service"]
    ds["delivery-service"]
    mq{{"RabbitMQ<br/>food.events (topic)"}}

    os -. "Feign: validate customer" .-> cs
    os -. "Feign: restaurant + menu" .-> rs
    ds -. "Feign: order details (admin actions)" .-> os
    ds -. "Feign: /internal/drivers" .-> cs

    os == "OrderPlacedEvent<br/>OrderCancelledEvent" ==> mq
    mq == "order.placed<br/>order.cancelled" ==> ds
    ds == "DeliveryStatusUpdatedEvent" ==> mq
    mq == "delivery.status.updated" ==> os
```

**Dotted arrows** are synchronous REST calls through OpenFeign, each wrapped in a Resilience4j circuit breaker with a fallback. **Thick arrows** are asynchronous events through RabbitMQ. Every queue has a dead letter queue on `food.events.dlx`. customer-service and restaurant-service call nobody, so they keep working whatever else is down.

## Request path

1. Every client request goes to the **API gateway** on port 8080. It is the only application port published by Docker.
2. The gateway's `JwtAuthenticationFilter` lets public endpoints through: register, login, and browsing restaurants. For everything else it checks the Bearer token (signature and expiry). An invalid request is rejected with `401` and never reaches a service. Any `X-User-*` headers the client sent are removed. The gateway then adds `X-User-Id`, `X-User-Role` and `X-Username` from the verified token.
3. `POST /api/orders` passes through a Redis-backed **rate limiter**: 5 requests in a burst, refilled at 1 per second, per user. Over the limit returns `429`.
4. The gateway matches the path to a route (`lb://<service-name>`). It asks **Eureka** for the service's instances and load-balances across them.
5. The service checks the JWT again (defense in depth), applies its own authorization rules, and uses only **its own database**.

## Place-order flow

```mermaid
sequenceDiagram
    autonumber
    actor C as Customer
    participant GW as API Gateway
    participant OS as order-service
    participant CS as customer-service
    participant RS as restaurant-service
    participant MQ as RabbitMQ
    participant DS as delivery-service

    C->>GW: POST /api/orders (Bearer JWT)
    GW->>GW: verify JWT, rate limit
    GW->>OS: forward (lb://order-service)
    OS->>CS: GET /api/customers/{id} (JWT forwarded)
    CS-->>OS: customer + saved address
    OS->>RS: GET /api/restaurants/{id}
    RS-->>OS: restaurant (active? owner? address)
    OS->>RS: GET /api/restaurants/{id}/menu
    RS-->>OS: menu items + current prices
    OS->>OS: validate items, compute total, save order (PLACED)
    OS-)MQ: OrderPlacedEvent (routing key order.placed)
    OS-->>GW: 201 Created
    GW-->>C: 201 Created  ← the customer stops waiting here

    MQ-)DS: OrderPlacedEvent
    DS->>CS: GET /internal/drivers
    CS-->>DS: drivers
    DS->>DS: create delivery, assign free driver (ASSIGNED)
    DS->>DS: send notifications (customer, restaurant, driver)

    Note over DS: later, the driver updates the delivery
    DS-)MQ: DeliveryStatusUpdatedEvent (PICKED_UP / DELIVERED)
    MQ-)OS: DeliveryStatusUpdatedEvent
    OS->>OS: order → OUT_FOR_DELIVERY / DELIVERED
```

In the monolith, creating the delivery and sending three notifications (each simulated at 400 ms) all happened **before** the response was sent. Order placement took about **1229 ms**. Now the response is sent right after the order is saved, and the remaining work happens asynchronously in delivery-service.

## Services

| Service | Port | Database | Owns | Calls (Feign) | Publishes | Consumes |
|---|---|---|---|---|---|---|
| **customer-service** | 8081 | `customer_db` | Customers, restaurant owners, drivers and admins (all `Customer` rows with a `Role`); issuing JWTs | – | – | – |
| **restaurant-service** | 8082 | `restaurant_db` | Restaurants, menu items | – | – | – |
| **order-service** | 8083 | `order_db` | Orders, order items | customer-service, restaurant-service | `OrderPlacedEvent`, `OrderCancelledEvent` | `DeliveryStatusUpdatedEvent` |
| **delivery-service** | 8084 | `delivery_db` | Deliveries, driver assignment, notifications | order-service, customer-service (`/internal/drivers`) | `DeliveryStatusUpdatedEvent` | `OrderPlacedEvent`, `OrderCancelledEvent` |
| **api-gateway** | 8080 | Redis | Routing, JWT check, rate limiting | all four (routing) | – | – |
| **eureka-server** | 8761 | in memory | Service registry | – | – | – |

## Data ownership

No service reads another service's database. Foreign keys that crossed domains in the monolith became **plain ID columns**. Where a service needs a few values from another domain, it **copies them** when the event happens. That keeps reads local and historical records stable.

```mermaid
erDiagram
    CUSTOMERS {
        bigint id PK
        string username
        string role "CUSTOMER | RESTAURANT_OWNER | DRIVER | ADMIN"
    }
    RESTAURANTS {
        bigint id PK
        bigint owner_id "ID only, no FK (customer_db)"
    }
    MENU_ITEMS {
        bigint id PK
        bigint restaurant_id FK
        decimal price
    }
    ORDERS {
        bigint id PK
        bigint customer_id "ID only"
        string customer_name "copied"
        bigint restaurant_id "ID only"
        string restaurant_name "copied"
        bigint restaurant_owner_id "copied"
        string pickup_address "copied"
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint menu_item_id "ID only"
        string menu_item_name "copied"
        decimal unit_price "copied"
    }
    DELIVERIES {
        bigint id PK
        bigint order_id "ID only, unique"
        bigint customer_id "copied"
        bigint restaurant_owner_id "copied"
        bigint driver_id "ID only"
        string driver_name "copied"
    }
    RESTAURANTS ||--o{ MENU_ITEMS : "same DB: real FK"
    ORDERS ||--o{ ORDER_ITEMS : "same DB: real FK"
```

## Messaging topology

| Exchange | Type | Routing key | Queue (owned by the consumer) | Dead letter queue |
|---|---|---|---|---|
| `food.events` | topic | `order.placed` | `delivery-service.order-placed` | `delivery-service.order-placed.dlq` |
| `food.events` | topic | `order.cancelled` | `delivery-service.order-cancelled` | `delivery-service.order-cancelled.dlq` |
| `food.events` | topic | `delivery.status.updated` | `order-service.delivery-status-updated` | `order-service.delivery-status-updated.dlq` |

- Events are published **after the database transaction commits** (`@TransactionalEventListener(AFTER_COMMIT)`).
- Consumers retry a failing message 3 times (after 1 s, then 2 s). After that the message is rejected, and RabbitMQ routes it through `food.events.dlx` to the queue's `.dlq`.
- Consumers are **idempotent**. Delivery is at-least-once, so a duplicate event changes nothing.

## Fault tolerance

| Failure | What happens |
|---|---|
| delivery-service down | Orders are still placed (`201`). `OrderPlacedEvent`s wait in a durable queue and are processed when the service returns. |
| restaurant-service or customer-service down | Order placement returns `503` with a clear message. After 50% of the last 10 calls fail, the circuit breaker **opens**: calls fail instantly for 10 s, then `HALF_OPEN` lets 3 test calls through. |
| customer-service down while a delivery is created | The `getDrivers` fallback returns an empty list. The delivery is created as `PENDING`, and an admin assigns a driver later. |
| A message cannot be processed | 3 retries, then the dead letter queue. `POST /api/deliveries/order/{orderId}` (admin) recreates a missing delivery by hand. |
| Redis down | The rate limiter lets requests through (fails open). Ordering keeps working. |

## Deployment (Docker Compose)

```mermaid
flowchart LR
    subgraph infra["1 · infrastructure"]
        pg[(postgres)]
        mq[rabbitmq]
        rd[(redis)]
    end
    eu["2 · eureka-server"]
    subgraph svc["3 · business services"]
        c[customer]
        r[restaurant]
        o[order]
        d[delivery]
    end
    gw["4 · api-gateway"]

    infra -->|healthy| eu -->|healthy| svc -->|all healthy| gw
```

Containers start only once the containers they depend on report **healthy** (`depends_on: condition: service_healthy`). The business services deliberately do **not** wait for each other: Eureka and the circuit breakers handle peers that are missing or late. Only the gateway (8080), the Eureka dashboard (8761), the RabbitMQ UI (15672) and Postgres (5433, for inspection) are published to the host.
