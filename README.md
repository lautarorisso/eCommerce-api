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

`docker compose` fails with a clear message if a required secret is missing. `.env` is git-ignored and excluded from the Docker image. The storefront (Mostrador) will be available at `http://localhost:8080`, Scalar API reference at `http://localhost:8080/scalar` (with "Login as customer / admin" buttons when demo mode is on; Swagger UI is still at `/swagger-ui.html`).

To stop and remove containers:
```bash
docker compose down
```
Add `-v` to also remove the database volume (all data is lost):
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
| `DEMO_MODE` | No | `false` (`true` in `.env.example`) | Enables `POST /api/auth/demo-login`, the demo users and the 30-product catalog |
| `MP_ACCESS_TOKEN` | For payments | - | Mercado Pago **test** access token (`TEST-...`). Without it `POST /api/orders/{id}/payment` answers 503 |
| `MP_WEBHOOK_SECRET` | No | - | Secret of the Mercado Pago webhook; when set, notifications must carry a valid `x-signature` |
| `MP_CURRENCY` | No | `ARS` | Currency of the checkout (must match your test account country) |
| `APP_BASE_URL` | No | `http://localhost:8080` | Public URL of the API, used for the webhook and return URLs. Mercado Pago can only call a public URL (use a tunnel such as ngrok in local) |
| `PAYMENTS_MANUAL` | No | `false` | Enables `PATCH /api/orders/{id}/pay`, which marks an order as paid without charging (development only) |

## Storefront

`frontend/` holds **Mostrador**, a small Astro storefront (plain HTML, CSS and JavaScript, no UI framework) that walks through the whole API: browse and filter the catalog, add to the cart (it logs in as the demo customer on the first add), confirm an order to reserve the stock, pay it with Mercado Pago and watch each product's bar move between available, reserved and sold. Switching to the demo admin shows the sales metrics, the orders to ship and a form to publish products. A strip at the bottom lists every request the page makes to the API.

The Docker image builds it and the API serves it at `/`. To work on it with hot reload:

```bash
docker compose up        # API on :8080
cd frontend
npm install
npm run dev              # http://localhost:4321, proxies /api to :8080
```

## Demo sandbox

With `DEMO_MODE=true` the API runs as a public sandbox:

- `POST /api/auth/demo-login` returns a token instantly, with no credentials: `{"role":"CUSTOMER"}` (default) or `{"role":"ADMIN"}`.
- The **demo admin** can create products (`POST /api/products`), restock them, ship and deliver orders (`PATCH /api/orders/{id}/ship`, `/deliver`) and read sales metrics (`GET /api/admin/metrics`: revenue, orders per status, best sellers, stock available / reserved / sold). It cannot create, edit or delete users.
- **Every 6 hours** (`demo.reset-cron`, default `0 0 */6 * * *`) the sandbox is reset: all orders and carts are cleared, every user except the two demo accounts is removed, products created by visitors are deleted and the 30 catalog products get their initial stock back (product ids stay the same).

## Postman collection

A collection with every endpoint (request bodies and saved responses taken from the OpenAPI examples) is generated automatically on every push to `main` and published on the `postman` branch. In Postman use **Import -> Link** with:

```
https://raw.githubusercontent.com/lautarorisso/eCommerce-api/postman/ecommerce-api.postman_collection.json
```

Run **Start here -> Demo login as customer** (or admin) first: it stores `{{token}}`, `{{userId}}` and `{{cartId}}` for the rest of the requests. Set `{{baseUrl}}` to your server (default `http://localhost:8080`). Pull requests also build it and attach it as the `postman-collection` artifact of the CI run. To generate it locally: run the tests (`./mvnw test`, which exports `target/openapi.json`) and then `node scripts/generate-postman.mjs target/openapi.json postman.json`.

## Stock and payments (Mercado Pago sandbox)

### Stock states

Every product tracks three quantities that always add up to the physical stock:

| State | Meaning |
|-------|---------|
| `stock` (available) | Can be sold right now |
| `reservedStock` | Set aside by an order that is not paid yet |
| `soldStock` | Deducted for good: the payment was confirmed |

Creating an order moves the quantities from *available* to *reserved* (all or nothing) and starts a countdown: **15 minutes** for `paymentMethod=CARD` (card or wallet, default) and **24 hours** for `paymentMethod=TRANSFER`. When the payment is approved they become *sold*; if the order is cancelled, the payment is rejected or the countdown ends (a task runs every minute) they go back to *available*. Each order keeps a one-way `stockStatus` (`RESERVED` -> `COMMITTED` or `RELEASED`), so repeated webhooks, a cancel after an expiration or a rejection after a cancel never release or deduct twice. Just before charging, `POST /api/orders/{orderId}/payment` checks again that the reservation is alive and still covers every item.

If a payment is approved after its reservation expired, the API tries to reserve the stock again; if someone else already took it, the payment is refunded automatically.

### Paying an order

1. Put your Mercado Pago **test** access token in `.env` (`MP_ACCESS_TOKEN=TEST-...`, from a test seller account) and, to receive the webhook, expose the API with a public URL (`APP_BASE_URL=https://your-tunnel.example`) and configure it as the notification URL of your application.
2. `POST /api/orders?cartId=...&paymentMethod=CARD` creates the order and reserves the stock.
3. `POST /api/orders/{orderId}/payment` returns `sandboxCheckoutUrl`. Open it and pay with a test card.
4. Mercado Pago calls `POST /api/payments/webhook`. The API reads the payment back from Mercado Pago and updates the order and the stock. Check it with `GET /api/orders/{orderId}` (`status`, `paymentStatus`) and `GET /api/products/{id}` (`stock`).

### Test cards (Argentina)

Use a test buyer (or the e-mail `test@testuser.com`) and any of these cards; the **cardholder name** decides the result:

| Card | Number | Security code | Expiry |
|------|--------|---------------|--------|
| Mastercard | `5031 7557 3453 0604` | `123` | `11/30` |
| Visa | `4509 9535 6623 3704` | `123` | `11/30` |
| American Express | `3711 803032 57522` | `1234` | `11/30` |

| Result | Cardholder name | Document |
|--------|-----------------|----------|
| Approved: order becomes `PAID`, reserved stock becomes sold | `APRO` | DNI `12345678` |
| Rejected: order is `CANCELLED`, stock goes back to available | `OTHE` | DNI `12345678` |
| Pending: order stays `PENDING`, reservation kept until it expires | `CONT` | - |

Other test cards and results are listed in the [Mercado Pago documentation](https://www.mercadopago.com.ar/developers/es/docs/checkout-pro/test-cards). Other countries use different card numbers.

### Database migrations

The schema is managed with Flyway (`src/main/resources/db/migration`); Hibernate only validates it (`ddl-auto=validate`). Databases created by earlier versions are baselined at version 1 automatically and then receive the newer migrations. `PostgresIntegrationTest` runs the migrations against a real PostgreSQL with Testcontainers and is skipped when Docker is not available.

On startup, `DataSeeder` creates 8 default categories (only when there are none).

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
