# API contracts

All endpoints are reached through the **API gateway** at `http://localhost:8080`. Endpoints marked *Auth* need the header `Authorization: Bearer <token>`. Get a token from `POST /api/customers/login`.

Each service also serves its own OpenAPI description at `/v3/api-docs` and Swagger UI at `/swagger-ui.html`. Those are reachable when the service runs locally on its own port; in Docker only the gateway is published.

## Conventions

**Roles:** `CUSTOMER`, `RESTAURANT_OWNER`, `DRIVER`, `ADMIN`.

**Error format.** Every service and the gateway return the same shape:
```json
{
  "timestamp": "2026-12-17T14:00:48.167Z",
  "status": 404,
  "error": "Not Found",
  "message": "Restaurant not found with id 999",
  "path": "/api/restaurants/999",
  "fieldErrors": null
}
```
`fieldErrors` is filled only for validation errors (`400`), e.g. `{"email": "must be a well-formed email address"}`.

| Status | Meaning |
|---|---|
| 400 | Validation failed or the business rule doesn't allow it (e.g. invalid status transition) |
| 401 | Missing, invalid or expired token (usually returned by the gateway) |
| 403 | Authenticated, but not allowed (wrong role or not the owner) |
| 404 | Resource doesn't exist, or the path isn't routed (e.g. `/internal/**`) |
| 409 | Conflict (username or email taken, delivery already exists) |
| 429 | Rate limit exceeded (order placement) |
| 503 | A service this one depends on is unavailable, or its circuit breaker is open |

---

## customer-service: `/api/customers`

| Method | Path | Access | Request | Response |
|---|---|---|---|---|
| POST | `/api/customers/register` | Public | `RegisterRequest` | `201` `AuthResponse` |
| POST | `/api/customers/login` | Public | `LoginRequest` | `200` `AuthResponse` · `401` |
| GET | `/api/customers/me` | Auth | – | `200` `CustomerResponse` |
| GET | `/api/customers/{id}` | Auth: self or ADMIN | – | `200` `CustomerResponse` · `403` · `404` |
| PUT | `/api/customers/{id}` | Auth: self or ADMIN | `UpdateCustomerRequest` | `200` `CustomerResponse` · `409` email taken |
| GET | `/api/customers` | ADMIN | – | `200` `CustomerResponse[]` |

**RegisterRequest**
| Field | Type | Rules |
|---|---|---|
| username | string | required, 3–50 chars, unique |
| email | string | required, valid email, unique |
| password | string | required, 8–100 chars |
| firstName, lastName | string | required |
| phone, deliveryAddress, city | string | optional |
| role | enum | optional, defaults to `CUSTOMER`; `ADMIN` is rejected |

**LoginRequest:** `{ "username": "alice", "password": "Password123!" }`

**UpdateCustomerRequest:** `email` (required), `firstName` (required), `lastName` (required), `phone`, `deliveryAddress`, `city`.

**AuthResponse**
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInMs": 86400000,
  "customer": { /* CustomerResponse */ }
}
```
The JWT carries `sub` (username), `userId` and `role`, signed with HS256 using the shared `JWT_SECRET`.

**CustomerResponse:** `id`, `username`, `email`, `firstName`, `lastName`, `phone`, `deliveryAddress`, `city`, `role`, `createdAt`.

### Internal endpoints (service-to-service only, not routed by the gateway)

| Method | Path | Used by | Response |
|---|---|---|---|
| GET | `/internal/drivers` | delivery-service (driver assignment) | `DriverResponse[]` |
| GET | `/internal/drivers/{id}` | delivery-service (manual assignment) | `DriverResponse` · `404` if not a driver |

**DriverResponse:** `id`, `firstName`, `lastName`, `phone`.

---

## restaurant-service: `/api/restaurants`

| Method | Path | Access | Request | Response |
|---|---|---|---|---|
| GET | `/api/restaurants?city=&cuisine=` | Public | – | `200` `RestaurantResponse[]` (active only) |
| GET | `/api/restaurants/{id}` | Public | – | `200` `RestaurantResponse` · `404` |
| GET | `/api/restaurants/{id}/menu?availableOnly=false` | Public | – | `200` `MenuItemResponse[]` |
| GET | `/api/restaurants/{id}/menu/{itemId}` | Public | – | `200` `MenuItemResponse` · `404` |
| POST | `/api/restaurants` | RESTAURANT_OWNER, ADMIN | `RestaurantRequest` | `201` `RestaurantResponse` (owner = caller) |
| PUT | `/api/restaurants/{id}` | Owner of the restaurant, ADMIN | `RestaurantRequest` | `200` `RestaurantResponse` |
| POST | `/api/restaurants/{id}/menu` | Owner, ADMIN | `MenuItemRequest` | `201` `MenuItemResponse` |
| PUT | `/api/restaurants/{id}/menu/{itemId}` | Owner, ADMIN | `MenuItemRequest` | `200` `MenuItemResponse` |
| DELETE | `/api/restaurants/{id}/menu/{itemId}` | Owner, ADMIN | – | `204`. Soft delete: sets `available=false` |

**RestaurantRequest:** `name` (required), `description`, `cuisineType` (required), `address` (required), `city` (required), `phone`, `estimatedDeliveryMinutes` (≥ 1), `active` (optional; defaults to true on create).

**RestaurantResponse:** `id`, `name`, `description`, `cuisineType`, `address`, `city`, `phone`, `active`, `estimatedDeliveryMinutes`, `ownerId`.

**MenuItemRequest:** `name` (required), `description`, `price` (required, ≥ 0.01), `category`, `available` (optional; defaults to true on create).

**MenuItemResponse:** `id`, `restaurantId`, `name`, `description`, `price`, `category`, `available`.

---

## order-service: `/api/orders`

| Method | Path | Access | Request | Response |
|---|---|---|---|---|
| POST | `/api/orders` | Auth (rate limited: 5 burst, 1/s per user) | `PlaceOrderRequest` | `201` `OrderResponse` · `400` · `404` · `429` · `503` |
| GET | `/api/orders/my` | Auth | – | `200` `OrderResponse[]` (newest first) |
| GET | `/api/orders/incoming` | RESTAURANT_OWNER, ADMIN | – | `200` orders at all restaurants the caller owns |
| GET | `/api/orders/restaurant/{restaurantId}` | Owner of that restaurant, ADMIN | – | `200` `OrderResponse[]` · `503` if restaurant-service is down |
| GET | `/api/orders/{id}` | The customer, the restaurant owner, ADMIN | – | `200` `OrderResponse` · `403` · `404` |
| PATCH | `/api/orders/{id}/status` | Restaurant owner, ADMIN | `{ "status": "CONFIRMED" }` | `200` `OrderResponse` · `400` invalid transition |
| POST | `/api/orders/{id}/cancel` | The customer, ADMIN | – | `200` `OrderResponse` · `400` if no longer cancellable |

**PlaceOrderRequest**
```json
{
  "restaurantId": 1,
  "items": [ { "menuItemId": 1, "quantity": 2 } ],
  "deliveryAddress": "optional, defaults to the customer's saved address",
  "specialInstructions": "optional, max 500 chars"
}
```
`quantity` must be between 1 and 50. Prices always come from restaurant-service, never from the client.

**Order status lifecycle**
```
PLACED → CONFIRMED → PREPARING → READY_FOR_PICKUP      (set by the restaurant owner via PATCH /status)
       → OUT_FOR_DELIVERY → DELIVERED                   (set automatically from DeliveryStatusUpdatedEvent)
PLACED | CONFIRMED → CANCELLED                          (POST /cancel)
```

**OrderResponse**
```json
{
  "id": 5,
  "status": "PLACED",
  "customerId": 2,
  "customerName": "Alice Mensah",
  "restaurantId": 1,
  "restaurantName": "Mama's Trattoria",
  "restaurantOwnerId": 4,
  "pickupAddress": "45 Cantonments Road, Accra",
  "items": [
    { "menuItemId": 1, "menuItemName": "Margherita Pizza", "quantity": 2, "unitPrice": 65.00, "subtotal": 130.00 }
  ],
  "totalAmount": 130.00,
  "deliveryAddress": "12 Oxford Street, Osu",
  "specialInstructions": "Ring the bell twice",
  "createdAt": "2026-12-17T14:07:50",
  "updatedAt": "2026-12-17T14:07:50"
}
```

---

## delivery-service: `/api/deliveries`

| Method | Path | Access | Request | Response |
|---|---|---|---|---|
| GET | `/api/deliveries?status=` | ADMIN | – | `200` `DeliveryResponse[]` |
| GET | `/api/deliveries/my` | Auth | – | Drivers: deliveries assigned to them. Others: deliveries of their own orders |
| GET | `/api/deliveries/order/{orderId}` | The customer, the driver, the restaurant owner, ADMIN | – | `200` `DeliveryResponse` · `404` |
| GET | `/api/deliveries/{id}` | Same as above | – | `200` `DeliveryResponse` · `404` |
| POST | `/api/deliveries/order/{orderId}` | ADMIN | – | `201` `DeliveryResponse` · `409` if it already exists · `400` if the order is cancelled |
| PUT | `/api/deliveries/{id}/driver` | ADMIN | `{ "driverId": 6 }` | `200` `DeliveryResponse` · `400` if picked up already, or the order was cancelled |
| PATCH | `/api/deliveries/{id}/status` | The assigned DRIVER, ADMIN | `{ "status": "PICKED_UP" }` | `200` `DeliveryResponse` · `400` invalid transition |

`POST /api/deliveries/order/{orderId}` is a **manual recovery** tool. Deliveries are normally created automatically from `OrderPlacedEvent`. Use this endpoint when an event ended up in the dead letter queue.

**Delivery status lifecycle**
```
PENDING (no driver available) → ASSIGNED → PICKED_UP → DELIVERED
PENDING | ASSIGNED → CANCELLED   (from OrderCancelledEvent, or when assigning a driver to a cancelled order)
```

**DeliveryResponse**
```json
{
  "id": 3,
  "status": "ASSIGNED",
  "orderId": 5,
  "orderTotal": 130.00,
  "restaurantName": "Mama's Trattoria",
  "pickupAddress": "45 Cantonments Road, Accra",
  "customerId": 2,
  "customerName": "Alice Mensah",
  "deliveryAddress": "12 Oxford Street, Osu",
  "driverId": 6,
  "driverName": "Dave Tetteh",
  "driverPhone": "+233200000006",
  "createdAt": "2026-12-17T14:07:51",
  "assignedAt": "2026-12-17T14:07:51",
  "pickedUpAt": null,
  "deliveredAt": null
}
```

---

## Event contracts (RabbitMQ)

Exchange `food.events` (topic, durable). Messages are JSON (`content_type: application/json`). Timestamps are ISO-8601 instants.

### OrderPlacedEvent: routing key `order.placed`
Publisher: order-service, after the order is saved. Consumer: delivery-service (`delivery-service.order-placed`).
```json
{
  "orderId": 5, "customerId": 2, "customerName": "Alice Mensah",
  "restaurantId": 1, "restaurantName": "Mama's Trattoria", "restaurantOwnerId": 4,
  "pickupAddress": "45 Cantonments Road, Accra", "deliveryAddress": "12 Oxford Street, Osu",
  "totalAmount": 130.00, "itemCount": 1, "occurredAt": "2026-12-17T14:07:50.123Z"
}
```
The event carries everything delivery-service needs to create the delivery, so it never has to call order-service back.

### OrderCancelledEvent: routing key `order.cancelled`
Publisher: order-service, after the cancellation commits. Consumer: delivery-service (`delivery-service.order-cancelled`).
```json
{ "orderId": 6, "customerId": 2, "restaurantOwnerId": 4, "occurredAt": "2026-12-17T14:08:10.456Z" }
```

### DeliveryStatusUpdatedEvent: routing key `delivery.status.updated`
Publisher: delivery-service, when a driver picks up or delivers. Consumer: order-service (`order-service.delivery-status-updated`).
```json
{ "deliveryId": 3, "orderId": 5, "customerId": 2, "status": "PICKED_UP", "driverId": 6, "occurredAt": "2026-12-17T14:20:00.000Z" }
```
`status` is `PICKED_UP` or `DELIVERED`. order-service maps them to `OUT_FOR_DELIVERY` and `DELIVERED`.

All consumers are idempotent: receiving the same event twice has no extra effect.

---

## Changes from the monolith API

Same paths, same request bodies. Some response fields changed because the data now belongs to another service:

| Endpoint | Change | Why | Where to get it now |
|---|---|---|---|
| Restaurant responses | `ownerName` **removed** | The owner's name lives in customer-service; browsing shouldn't depend on it | `ownerId`, then customer-service |
| Order responses | `deliveryId`, `deliveryStatus`, `driverName` **removed** | The delivery is created asynchronously and lives in delivery-service | `GET /api/deliveries/order/{orderId}` |
| Order responses | `restaurantOwnerId`, `pickupAddress` **added** | Copied when the order is placed; delivery-service reads them | – |
| Delivery responses | `orderStatus`, `customerPhone` **removed** | Owned by order-service and customer-service | `GET /api/orders/{id}` |
| `POST /api/orders` | No longer creates the delivery before responding | Event-driven (`OrderPlacedEvent`) | The delivery appears about a second later |
| `PATCH /api/deliveries/{id}/status` | No longer updates the order in the same request | The order follows through `DeliveryStatusUpdatedEvent` | – |
| `GET /api/orders/{id}` | Drivers can no longer read orders | A driver's data is on the delivery | `GET /api/deliveries/{id}` |
| `POST /api/deliveries/order/{orderId}` | **New** (ADMIN) | Manual recovery for failed events | – |
| `POST /api/orders` | Can return **429** and **503** | Rate limiting, circuit breakers | – |
