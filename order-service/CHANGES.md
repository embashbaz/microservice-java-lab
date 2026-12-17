# order-service: what changed from the monolith

Port 8083, database `order_db`, Eureka name `order-service`.

| Monolith | Microservice | Why |
|---|---|---|
| `Order.customer` (FK to customers) | `customerId` + copied `customerName` | customers live in customer_db |
| `Order.restaurant` (FK to restaurants) | `restaurantId` + copied `restaurantName`, `restaurantOwnerId`, `pickupAddress` | historical record; permission checks with no remote call; delivery-service needs the pickup address |
| `Order.delivery` (one-to-one) | removed | delivery data belongs to delivery-service |
| `OrderItem.menuItem` (FK) | `menuItemId` + copied `menuItemName` | menu lives in restaurant_db; `unitPrice` was already copied |
| `CustomerRepository` / `RestaurantRepository` / `MenuItemRepository` calls | Feign: `CustomerClient`, `RestaurantClient` | REST between services, found through Eureka |
| Menu item lookups: one `findById` per item | one `GET /api/restaurants/{id}/menu` per order | avoids N network calls; also proves the item belongs to the restaurant |
| JPQL join `orders -> restaurants -> customers` for incoming orders | `findByRestaurantOwnerIdOrderByCreatedAtDesc` | thanks to the copied `restaurantOwnerId` |
| `deliveryService.createDeliveryForOrder` + 2 notification calls in `placeOrder` | removed (comment marks where `OrderPlacedEvent` goes in Phase 6) | these blocked the response for ~1200 ms |
| `deliveryService.cancelDeliveryForOrder` in `cancel` | removed (Phase 6: `OrderCancelledEvent`) | |
| Drivers could read orders | removed | drivers use delivery-service |
| `OrderResponse.deliveryId/deliveryStatus/driverName` | removed; `restaurantOwnerId`, `pickupAddress` added | API contract change: document it |

New pieces:
- `client/AuthForwardingInterceptor`: forwards the caller's JWT on every Feign call.
- `ServiceUnavailableException` -> HTTP 503 when a dependency is down (Resilience4j adds circuit breakers in Phase 7).
- `placeOrder` holds no DB transaction during the remote calls (`Propagation.NOT_SUPPORTED`).
- Feign timeouts in `application.yml` (connect 2 s, read 5 s).
- `JwtService` only verifies tokens; customer-service issues them.
- No `DataSeeder`: orders are created by users.
