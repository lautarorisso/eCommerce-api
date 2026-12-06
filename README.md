# eCommerce API

REST API for an e-commerce system with shopping cart, order management, and JWT authentication. Built as a portfolio project demonstrating clean architecture, security best practices, and comprehensive testing.

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Language | Java 21 |
| Framework | Spring Boot 4.0.5 |
| Security | Spring Security + JWT (jjwt 0.12.6) |
| Database | PostgreSQL 16 (H2 for tests) |
| ORM | Hibernate / Spring Data JPA |
| Validation | Jakarta Bean Validation |
| Mapping | MapStruct 1.6.3 |
| API Docs | SpringDoc OpenAPI 3.0.2 (Swagger UI) |
| Build | Maven |
| Container | Docker + Docker Compose |

## Features

- **Authentication & Authorization** — JWT-based auth with role-based access control (USER / ADMIN)
- **CRUD Operations** — Full management of users, products, categories
- **Shopping Cart** — Add, update, remove products; each user has one active cart
- **Order Lifecycle** — State machine: PENDING → PAID → SHIPPED → DELIVERED (or CANCELLED from PENDING)
- **Pagination & Filters** — All list endpoints support pagination and query filters
- **Rate Limiting** — Login endpoint limited to 5 attempts per minute per IP
- **Stock Management** — Stock validation on order creation, restock endpoint for admins
- **Scheduled Tasks** — Automatic cart abandonment after inactivity
- **Swagger UI** — Interactive API documentation at `/swagger-ui.html`

## Getting Started

**Prerequisites:** Docker with Docker Compose.

1. Create your `.env` from the template:
```bash
cp .env.example .env
```

2. Set the two required secrets in `.env` (they have no default on purpose):
   - `DB_PASSWORD`: any password for a new local PostgreSQL container. If you already have a `pgdata` volume from an earlier version, keep the password it was created with (the old default was `secret`), or change the role password in the database (`ALTER USER ... PASSWORD '...'`) and the value in `.env` together. PostgreSQL does not update the password of an existing volume from `POSTGRES_PASSWORD`, and you don't need to delete the volume.
   - `JWT_SECRET`: at least 32 characters. Generate one with `openssl rand -base64 48`.

3. Build and start:
```bash
docker compose up --build
```

`docker compose` fails with a clear message if a required secret is missing. `.env` is git-ignored and excluded from the Docker image. The app will be available at `http://localhost:8080` and Swagger UI at `http://localhost:8080/swagger-ui.html`.

### Demo admin user

When the database is empty, `DataSeeder` creates a demo administrator so you can try the protected endpoints right away:

| Email | Password |
|-------|----------|
| `admin@demo.com` | `Admin1234` |

Log in with `POST /api/auth/login` and use the returned token in the `Authorization: Bearer <token>` header (or the Authorize button in Swagger UI).

> These credentials are public and only meant for demos. Remove or change this user before using the API anywhere real.

To stop and remove containers:
```bash
docker compose down
```
Add `-v` to also remove the database volume (the demo admin is created again on the next start):
```bash
docker compose down -v
```

## Environment Variables

Configuration comes from `.env` (see `.env.example`). **Secrets are required and have no default**; everything else has a harmless default.

| Variable | Required | Default | Description |
|----------|----------|---------|-------------|
| `DB_PASSWORD` | Yes | - | Database password |
| `JWT_SECRET` | Yes | - | Secret key for JWT signing (min 32 chars) |
| `APP_PORT` | No | `8080` | Host port where the API is published |
| `DB_PORT` | No | `5432` | Host port where Postgres is published (localhost only) |
| `DB_USER` | No | `user` | Database username |
| `JWT_EXPIRATION_HOURS` | No | `24` | Token lifetime in hours |
| `CORS_ALLOWED_ORIGINS` | No | `http://localhost:3000,http://localhost:5173` | Comma-separated list of origins allowed by CORS |
| `SHOW_SQL` | No | `false` | Log SQL statements |

### Database migrations

The schema is managed with Flyway (`src/main/resources/db/migration`); Hibernate only validates it (`ddl-auto=validate`). Databases created by earlier versions are baselined at version 1 automatically and then receive the newer migrations. `PostgresIntegrationTest` runs the migrations against a real PostgreSQL with Testcontainers and is skipped when Docker is not available.

On startup, `DataSeeder` creates the demo admin user (only when there are no users) and 8 default categories (only when there are none).

## Authentication Flow

1. **Register** or **Login** via `POST /api/auth/register` or `POST /api/auth/login`
2. Receive a JWT token in the response
3. Include the token in subsequent requests:
```
Authorization: Bearer <token>
```
4. Endpoints are protected by role:
   - **Public** — product listing, categories, auth endpoints
   - **Authenticated** — cart, orders, user profile
   - **ADMIN only** — user management, product/category management

## API Endpoints

### Authentication

| Method | Endpoint | Description | Auth |
|--------|----------|-------------|------|
| `POST` | `/api/auth/register` | Register a new user | Public |
| `POST` | `/api/auth/login` | Login and get JWT token | Public |

### Users

| Method | Endpoint | Description | Auth |
|--------|----------|-------------|------|
| `GET` | `/api/users/me` | Get current user profile | Authenticated |
| `GET` | `/api/users` | List all users (paginated) | ADMIN |
| `GET` | `/api/users/{userId}` | Get user by ID | ADMIN |
| `POST` | `/api/users` | Create a user | ADMIN |
| `PATCH` | `/api/users/{userId}` | Update a user | ADMIN |
| `DELETE` | `/api/users/{userId}` | Soft-delete a user and remove their cart (blocked if the user has orders or is the last admin) | ADMIN |
| `PATCH` | `/api/users/{userId}/restore` | Restore a soft-deleted user | ADMIN |

### Products

| Method | Endpoint | Description | Auth |
|--------|----------|-------------|------|
| `GET` | `/api/products` | List products (paginated, filterable) | Public |
| `GET` | `/api/products/{productId}` | Get product by ID | Public |
| `POST` | `/api/products` | Create a product | ADMIN |
| `PATCH` | `/api/products/{productId}` | Update a product | ADMIN |
| `DELETE` | `/api/products/{productId}` | Soft-delete a product (blocked if it is in a non-cancelled order; it is removed from all carts) | ADMIN |
| `PATCH` | `/api/products/{productId}/restore` | Restore a soft-deleted product | ADMIN |
| `PATCH` | `/api/products/{productId}/restock` | Add stock quantity | ADMIN |

**Product filters:** `search`, `minPrice`, `maxPrice`, `inStock`, `categoryId`

### Categories

| Method | Endpoint | Description | Auth |
|--------|----------|-------------|------|
| `GET` | `/api/categories` | List all categories | Public |
| `GET` | `/api/categories/{id}` | Get category by ID | Public |
| `POST` | `/api/categories` | Create a category | ADMIN |
| `PATCH` | `/api/categories/{id}` | Update a category | ADMIN |
| `DELETE` | `/api/categories/{id}` | Soft-delete a category | ADMIN |
| `PATCH` | `/api/categories/{id}/restore` | Restore a soft-deleted category | ADMIN |

### Cart

| Method | Endpoint | Description | Auth |
|--------|----------|-------------|------|
| `GET` | `/api/carts/user/{userId}` | Get active cart for user | Authenticated |
| `POST` | `/api/carts/{cartId}/items` | Add product to cart | Authenticated |
| `PATCH` | `/api/carts/{cartId}/items/{productId}` | Update item quantity | Authenticated |
| `DELETE` | `/api/carts/{cartId}/items/{productId}` | Remove item from cart | Authenticated |
| `DELETE` | `/api/carts/{cartId}` | Clear cart | Authenticated |
| `PATCH` | `/api/carts/{cartId}/recover` | Reactivate an ABANDONED cart | Authenticated |

### Orders

| Method | Endpoint | Description | Auth |
|--------|----------|-------------|------|
| `POST` | `/api/orders` | Create order from cart | Authenticated |
| `GET` | `/api/orders` | List orders (paginated). Admins see all (optional `userId` filter); users see their own | Authenticated |
| `GET` | `/api/orders/user/{userId}` | List user orders (paginated) | Authenticated |
| `GET` | `/api/orders/{orderId}` | Get order by ID | Authenticated |
| `PATCH` | `/api/orders/{orderId}/cancel` | Cancel order (PENDING only; restores stock) | Authenticated |
| `PATCH` | `/api/orders/{orderId}/pay` | Pay order (PENDING only; simulated, no payment provider) | Authenticated |
| `PATCH` | `/api/orders/{orderId}/ship` | Ship order (PAID only; JSON body with `shippingAddress` and `trackingNumber`) | ADMIN |
| `PATCH` | `/api/orders/{orderId}/deliver` | Deliver order (SHIPPED only) | Authenticated |

**Order status flow** (paying records `paidAt`; shipping requires `shippingAddress` and `trackingNumber` and records `shippedAt`):

```
PENDING ──► PAID ──► SHIPPED ──► DELIVERED
  │
  └──► CANCELLED
```

PENDING orders that are not paid within 24 hours are cancelled automatically and their stock is restored.

**Order filters:** `status`, `minTotal`, `maxTotal`

## Testing

```bash
mvn test
```

90 tests across 6 areas:

| Area | Scope | Tests |
|------|-------|-------|
| Security | JwtService, SecurityUtils, JwtFilter, RateLimitInterceptor | 23 |
| Services | Stock lifecycle, order state machine, cart recovery, error paths | 41 |
| Controllers | WebMvc layer with mock security | 14 |
| Model | Entity invariants (stock, soft delete) | 10 |
| Exceptions | HTTP status mapping (IllegalStateException → 409) | 1 |
| Integration | Full flow: register → login → cart → order | 1 |

Tests use an H2 in-memory database with the `test` profile.

## Project Structure

```
src/main/java/com/lautarorisso/eCommerce_api/
├── config/           # DataSeeder, OpenApiConfig
├── controller/       # REST controllers (6)
├── dto/
│   ├── request/      # Incoming DTOs
│   └── response/     # Outgoing DTOs
├── enums/            # Role, CartStatus, OrderStatus
├── exceptions/       # Custom exceptions + GlobalExceptionHandler
├── mapper/           # MapStruct mappers
├── model/            # JPA entities
├── repository/       # Spring Data repositories
├── scheduler/        # Scheduled tasks (cart cleanup)
├── security/         # JWT filter, SecurityConfig, SecurityUtils
├── service/          # Service interfaces
│   └── impl/         # Service implementations
└── specification/    # JPA Specifications for dynamic queries
```

## License

This project is for educational purposes.
