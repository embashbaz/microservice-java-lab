# Testing

There are two kinds of tests:

**Automated end-to-end tests:** a Postman collection that runs every endpoint through the API gateway.


Start from a clean system for repeatable results:
```bash
docker compose down -v
docker compose up -d --build
docker compose ps        # wait until all 10 containers are (healthy)
```

---

## 1. Automated: Postman collection

**Files:** `postman/food-delivery-microservices.postman_collection.json` and `postman/food-delivery.postman_environment.json`

**Run:** Postman → Import both files → select the environment → right-click the collection → **Run collection** → Run. Or with the Newman CLI:
```bash
npx newman run postman/food-delivery-microservices.postman_collection.json \
  -e postman/food-delivery.postman_environment.json
```

| Folder | What it covers |
|---|---|
| 0. Gateway and discovery | Gateway health; all 5 routes loaded |
| 1. Customers and auth | Register, login (customer, owner, admin), profile, admin list, `403` on another user's profile |
| 2. Restaurants and menus | Public browsing, owner CRUD on restaurants and menu items, `403` for customers; `ownerId` instead of `ownerName` |
| 3. Full order flow (event-driven) | Place order → the delivery is **created and assigned automatically** → driver picks up → order becomes `OUT_FOR_DELIVERY` **automatically** → delivered → order `DELIVERED` |
| 4. Cancellation, admin and recovery | Second order, admin reassigns the driver, recovery endpoint returns `409`, cancel → delivery `CANCELLED` **automatically** |
| 5. Gateway security | `401` without token, `401` with an invalid token (gateway message), spoofed `X-User-Role` ignored, `/internal/**` not routed (`404`) |
| 6. Rate limiting | 8 simultaneous orders → some `429` |

Requests marked **[event]** wait 2 seconds before they run. The change they check arrives asynchronously through RabbitMQ (eventual consistency).

**Result:** 67 / 67 tests passed 

---

## 2. Manual: fault tolerance and messaging

Log in through Postman first, so you have a customer token for placing orders (the "Place order (customer)" request).

### T1. Orders keep working while delivery-service is down
```bash
docker compose stop delivery-service
```
Place 2 orders (Postman → *Place order (customer)*, twice).

| Expected | Actual |
|---|---|
| Both return `201 Created` | |
| RabbitMQ UI (http://localhost:15672 → Queues): `delivery-service.order-placed` shows **2 Ready** messages | |


### T2. Queued events are processed when the service returns
```bash
docker compose start delivery-service
docker compose logs -f delivery-service    # watch for "Received OrderPlacedEvent"
```

| Expected | Actual |
|---|---|
| The queue drains to 0 | |
| `GET /api/deliveries/order/{id}` returns a delivery for both orders | |

### T3. Circuit breaker opens when restaurant-service is down
```bash
docker compose stop restaurant-service
```
Place 6 orders quickly.

| Expected | Actual |
|---|---|
| The first few: `503` "Restaurant service is unavailable", each taking a moment | |
| The last ones: `503` "Restaurant service is temporarily unavailable", **instantly** (circuit open) | |

```bash
docker compose exec order-service curl -s localhost:8083/actuator/circuitbreakers
```

| Expected | Actual |
|---|---|
| `RestaurantClient#getRestaurant(Long)` in state `OPEN` | |


### T4. Circuit breaker recovers
```bash
docker compose start restaurant-service
# wait for (healthy), then about 10 s
docker compose exec order-service curl -s localhost:8083/actuator/circuitbreakers
```
Place 3 orders.

| Expected | Actual |
|---|---|
| State `HALF_OPEN` before the orders, `CLOSED` after | |

The full history is at `docker compose exec order-service curl -s localhost:8083/actuator/circuitbreakerevents`.

### T5. 4xx responses don't open the circuit
Place 6 orders with `"restaurantId": 999`.

| Expected | Actual |
|---|---|
| `404 Restaurant not found` every time; the breaker stays `CLOSED` | |

### T6. Isolation: other domains keep working
```bash
docker compose stop order-service
```

| Expected | Actual |
|---|---|
| `GET /api/restaurants` → `200` | |
| `POST /api/customers/login` → `200` | |
| `GET /api/orders/my` → `503`/`500` from the gateway (no instance) | |

```bash
docker compose start order-service
```

### T7. Graceful degradation: no drivers available
```bash
docker compose stop customer-service
```
Publish an `OrderPlacedEvent` by hand (RabbitMQ UI → Exchanges → `food.events` → Publish message): routing key `order.placed`, property `content_type` = `application/json`, payload:
```json
{"orderId":9001,"customerId":2,"customerName":"Alice Mensah","restaurantId":1,"restaurantName":"Mama's Trattoria","restaurantOwnerId":4,"pickupAddress":"45 Cantonments Road, Accra","deliveryAddress":"12 Oxford Street, Osu","totalAmount":130.00,"itemCount":1,"occurredAt":"2026-12-17T12:00:00Z"}
```

| Expected | Actual |
|---|---|
| delivery-service log: `Driver list unavailable (...) delivery will stay PENDING` | |
| A delivery for order 9001 exists with status `PENDING` (`GET /api/deliveries?status=PENDING` as admin, once customer-service is started again for the login) | |

```bash
docker compose start customer-service
```

### T8. Dead letter queue
RabbitMQ UI → Queues → `order-service.delivery-status-updated` → **Publish message**. Property `content_type` = `application/json`, payload:
```json
{"deliveryId":1,"orderId":99999,"customerId":2,"status":"DELIVERED","driverId":6,"occurredAt":"2026-12-17T12:00:00Z"}
```

| Expected | Actual |
|---|---|
| order-service log: 3 failed attempts, "Order not found with id 99999" | |
| The message is in `order-service.delivery-status-updated.dlq` | |


### T9. Rate limiting
Run folder **6. Rate limiting** in Postman.

| Expected | Actual |
|---|---|
| The console shows a mix such as `201, 201, 201, 201, 201, 429, 429, 429` | |

### T10. Performance: the reason for the migration
```bash
docker compose logs order-service | grep "placed in"
```

| | Order placement |
|---|---|
| Monolith (server log, `placed in N ms`) | **1229 ms** (3 × 400 ms synchronous notifications + delivery creation) |
| Microservices (server log, `placed in N ms`) | 28 ms |
| Microservices (Postman response time through the gateway, warm) | 51 ms |

The notification work still exists (the 400 ms delays are still simulated), but it now runs in delivery-service after the customer already has their response.
