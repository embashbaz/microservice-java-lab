# delivery-service: what changed from the monolith

Port 8084, database `delivery_db`, Eureka name `delivery-service`.

| Monolith | Microservice | Why |
|---|---|---|
| `Delivery.order` (one-to-one FK) | `orderId` (unique) + copied `customerId`, `customerName`, `restaurantOwnerId`, `restaurantName`, `orderTotal` | orders live in order_db; reading a delivery needs no remote call |
| `Delivery.driver` (FK to customers) | `driverId` + copied `driverName`, `driverPhone` | drivers are Customer rows with role DRIVER in customer-service |
| `customerRepository.findByRole(DRIVER)` | Feign `GET /internal/drivers` on customer-service | |
| `customerRepository.findById(driverId)` | Feign `GET /internal/drivers/{id}` | |
| `order.getRestaurant().getAddress()` for pickup | `pickupAddress` read from order-service's `OrderResponse` | |
| JPQL join `deliveries -> orders -> customers` | `findByCustomerIdOrderByCreatedAtDesc` | copied `customerId` |
| `updateStatus` also wrote `order.status` | removed (comment marks where `DeliveryStatusUpdatedEvent` goes in Phase 6) | one service must not write another's data |
| Delivery created inside `OrderService.placeOrder` | `POST /api/deliveries/order/{orderId}` (ADMIN) fetches the order via Feign and creates it | until Phase 6; afterwards `OrderPlacedEvent` does it and this stays as a recovery tool |
| `DeliveryResponse.orderStatus`, `customerPhone` | removed | owned by other services: document the API change |

Behaviour worth knowing:
- `assignDriver` fetches the order from order-service first (acceptance criterion 1.2), and cancels the delivery if the order was cancelled.
- If customer-service is down while creating a delivery, the delivery is still created as `PENDING` (graceful degradation); an admin assigns a driver later.
- `cancelForOrder(orderId)` exists for the Phase 6 `OrderCancelledEvent` consumer.
- The `/internal/**` driver endpoints are service-to-service only; the gateway will not route them.
