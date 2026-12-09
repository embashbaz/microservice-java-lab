# Food Delivery Platform

Backend for a food delivery platform: customer accounts, restaurants and menus, ordering, and delivery tracking with notifications. Spring Boot application backed by PostgreSQL.

## Tech stack

| Area | Choice |
|------|--------|
| Language / framework | Java 21, Spring Boot 3.5 (Web, Data JPA, Security, Validation, Actuator) |
| Database | PostgreSQL 16 |
| Auth | Stateless JWT (jjwt), BCrypt password hashing |
| API docs | springdoc-openapi (Swagger UI) |
| Build | Maven (wrapper included — no local Maven needed) |
| Tests | JUnit 5 + MockMvc against in-memory H2 |

## Prerequisites

- JDK 21
- Docker Desktop (for PostgreSQL)
- Postman (optional, for the provided collection)

## Run it

**1. Start PostgreSQL** (from the repository root):

```bash
docker compose up -d
```

**2. Start the application:**

```bash
cd food-delivery-monolith
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

**3. Try it:**

- API base URL: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health: `http://localhost:8080/actuator/health`

**4. Run the tests** (no database required — they use H2):

```bash
./mvnw test
```

### Configuration

All settings live in [`application.yml`](food-delivery-monolith/src/main/resources/application.yml) and can be overridden with environment variables:

| Variable | Default | Purpose |
|----------|---------|---------|
| `DB_URL` | `jdbc:postgresql://localhost:5432/food_delivery_db` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `postgres` / `postgres` | Database credentials |
| `DB_PORT` | `5432` | Host port published by `docker compose` (change it if 5432 is taken, and update `DB_URL` to match) |
| `JWT_SECRET` | dev-only value | HMAC signing key, at least 32 characters |
| `SEED_PASSWORD` | see `app.seed.default-password` | Password of the demo accounts |

### Demo data

On first start against an empty database, the application inserts three restaurants with menus and these accounts. They all share the password configured as `app.seed.default-password` in `application.yml`.

| Username | Role | Notes |
|----------|------|-------|
| `admin` | `ADMIN` | Can see and do everything |
| `alice`, `kofi` | `CUSTOMER` | Have a saved delivery address |
| `bob` | `RESTAURANT_OWNER` | Owns *Mama's Trattoria* and *Spice Route* (Accra) |
| `carol` | `RESTAURANT_OWNER` | Owns *Kumasi Grill House* (Kumasi) |
| `dave`, `erin` | `DRIVER` | Receive delivery assignments |

To reset the data: `docker compose down -v && docker compose up -d`.

### Postman

Import [`postman/food-delivery-monolith.postman_collection.json`](postman/food-delivery-monolith.postman_collection.json), set the `password` collection variable to the seed password, and run the folders top to bottom. Requests chain automatically (tokens and ids are stored as collection variables).

