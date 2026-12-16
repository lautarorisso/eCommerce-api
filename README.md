# eCommerce API

![Purchase in the store paid with the Digital Money House wallet](docs/demo/tienda-billetera.gif)

A full purchase: the cart in the store, the payment with the wallet, the purchase in the buyer's activity and the sale on the merchant side.

A Spring Boot e-commerce backend with a public sandbox: one-click demo accounts, a 30-product catalog, stock reservations that expire, and payments with [Digital Money House](https://github.com/lautarorisso/digital-money-house), a digital wallet I also built. It also ships a small storefront that uses the API end to end.

The project is meant to show backend design choices: stock consistency under concurrency, idempotent payment handling, secure defaults, and a setup that runs with one command.

| Catalog with live stock | Order timeline | Admin panel |
|---|---|---|
| ![Catalog: each product shows available, reserved and sold units](docs/img/catalogo.png) | ![An order's timeline, from payment to a refunded return](docs/img/pedido.png) | ![Admin panel with sales metrics and the store's wallet balance](docs/img/admin.png) |

The storefront is in Spanish (the store is "Tienda"); the code and the API are in English.

## Quick start

Requires Docker with Docker Compose.

```bash
git clone https://github.com/lautarorisso/eCommerce-api
cd eCommerce-api
cp .env.example .env
docker compose up --build
```

`.env.example` holds local development values that work as they are, so there is nothing to edit. They are public: a server uses its own (see [Production](#production)).

| What | Where |
|------|-------|
| Storefront | http://localhost:8090 |
| API reference (Scalar) | http://localhost:8090/scalar |
| Health check | http://localhost:8090/health |

The store runs on port 8090 because the wallet's gateway uses 8080. Change `APP_PORT` and `APP_BASE_URL` in `.env` to use another one. Stop with `docker compose down`; add `-v` to delete the local database too.

### With the wallet

The catalog, cart, orders and admin panel work on their own. To pay an order, start [Digital Money House](https://github.com/lautarorisso/digital-money-house) next to it. Both `.env.example` files already share the same secrets, so again nothing to edit:

```bash
cd ..
git clone https://github.com/lautarorisso/digital-money-house
cd digital-money-house
cp .env.example .env
docker compose up -d --build
```

Open http://localhost:8090, add products to the cart and pay with "Billetera Digital Money House": the store sends you to the wallet (http://localhost:4321) to confirm, and the wallet brings you back with the order paid. The "Mi billetera" and "Ir a la Tienda" links move between the two projects.

## Try it

With `DEMO_MODE=true` (the default in `.env.example`):

1. `POST /api/auth/demo-login` with `{"role":"CUSTOMER"}` or `{"role":"ADMIN"}` returns a JWT. No credentials needed.
2. Add products to a cart, then `POST /api/orders?cartId=...` with `{"shippingAddress": "..."}` to reserve the stock.
3. `POST /api/orders/{orderId}/payment` returns the wallet page where the buyer confirms the payment. This step needs Digital Money House running (see [With the wallet](#with-the-wallet)).

Each customer demo login creates a separate visitor with its own cart and orders, so people trying the demo at the same time never see each other's data. The demo admin is shared: it can manage products and categories, restock, ship and deliver orders, and read sales metrics, but it cannot read or change users. The reset finds the demo catalog by a fixed key, so whatever visitors rename, delete or create is undone.

**Postman.** A collection with every endpoint is generated on each push to `main` and published on the `postman` branch. In Postman, use **Import → Link** with:

```
https://raw.githubusercontent.com/lautarorisso/eCommerce-api/postman/ecommerce-api.postman_collection.json
```

Run **Start here → Demo login as customer** first. It stores the token and IDs that the other requests use.

## Highlights

- **Stock that stays consistent.** Each product tracks available, reserved and sold units. Reservations expire (15 minutes for card or wallet, 24 hours for bank transfer) and a scheduled job releases them. Repeated webhooks, cancellations or expirations never release or deduct twice.
- **Payments with my own wallet.** The store is a merchant in [Digital Money House](https://github.com/lautarorisso/digital-money-house): buyers confirm the payment with their wallet, and each purchase or refund shows up in their wallet activity. Before changing an order, the API reads the payment back from the wallet. An approved payment whose reservation has already expired gets the stock reserved again, or is refunded if the stock is gone.
- **Security.** Stateless JWT with roles (customer, admin), no secret has a default in the code (the example env file holds public, local-only values), per-IP rate limits, and RFC 7807 error responses.
- **Public sandbox.** Demo logins that need no credentials, and an automatic reset of the demo data every 6 hours.
- **Documented and tested.** OpenAPI with a Scalar reference, a generated Postman collection, about 150 tests, and PostgreSQL integration tests with Testcontainers.

## Architecture

```mermaid
flowchart LR
    B[Browser] --> A["eCommerce API (Spring Boot)<br/>serves the storefront too"]
    A --> P[(PostgreSQL)]
    A -->|create payment, read it back| W[Digital Money House]
    W -.->|signed webhook| A
    B -->|confirms the payment| W
```

One container serves the API and the storefront (same origin, so no CORS in the browser). The wallet is a separate project with its own services, database and Keycloak.

## How it works

### Stock

Every product keeps three quantities that always add up to the physical stock:

| Field | Meaning |
|-------|---------|
| `stock` | Available: can be sold now |
| `reservedStock` | Held by an order that is not paid yet |
| `soldStock` | Deducted for good: payment confirmed |

Creating an order moves units from available to reserved, all or nothing, and starts a countdown. When the payment is approved the units become sold. If the order is cancelled, the payment is rejected, or the countdown ends (checked every minute), the units return to available.

Each order has a one-way `stockStatus` (`RESERVED` → `COMMITTED` or `RELEASED`). That status makes every transition idempotent. Just before charging, the API checks again that the reservation is still valid and covers every item.

### Orders

```
PENDING ──► PAID ──► SHIPPED ──► DELIVERED ──► RETURN_REQUESTED ──► RETURN_APPROVED ──► RETURNED
   │          └──────────┘            ▲                │
   │               └──► REFUNDED      └─── rejected ───┘
   └──► CANCELLED
```

The customer gives the shipping address when ordering. Shipping (`PATCH /api/orders/{id}/ship`, admin) generates the tracking number.

**Returns.** Up to 30 days after delivery, the customer can ask once to return an order, with a reason (`POST /api/orders/{id}/return`). The admin approves it, which generates a code to ship the package back, or rejects it with a reason the customer sees. When the package arrives (`PATCH /api/admin/orders/{id}/return/receive`), the whole payment goes back to the buyer's wallet and the units back to available stock, in one transaction: if the wallet refuses the refund, nothing changes.

An admin refund (`POST /api/admin/orders/{orderId}/refund`) or a refund from the wallet moves a paid order to `REFUNDED`: before shipping the units return to available, after shipping they stay sold. Timestamps in responses are UTC (ISO 8601 with `Z`).

### Payments

Payments go through [Digital Money House](https://github.com/lautarorisso/digital-money-house). The store is a merchant there, with its own wallet account and its own Keycloak client.

```mermaid
sequenceDiagram
    participant B as Buyer
    participant S as eCommerce API
    participant W as Digital Money House
    B->>S: POST /api/orders/{id}/payment
    S->>W: Create payment (client credentials)
    W-->>S: Payment id and wallet page
    S-->>B: checkoutUrl
    B->>W: Confirms with their wallet
    W->>W: Moves the money to the store account
    W-)S: Signed webhook with the payment id
    S->>W: Reads the payment back
    S->>S: Order PAID, reserved stock sold
    W-->>B: Back to the store (?order=id&payment=approved)
```

1. `DMH_CLIENT_SECRET` here is the wallet's `MOSTRADOR_CLIENT_SECRET`, and `DMH_WEBHOOK_SECRET` is its `MOSTRADOR_WEBHOOK_SECRET`. The containers reach each other through `host.docker.internal`.
2. The wallet calls `POST /api/payments/webhook` with only the payment id, signed with HMAC-SHA256. The API reads the payment back and updates the order and its stock. A payment that arrives after the reservation expired takes the stock again if it is still there; one that arrives after the customer cancelled the order is refunded. If the buyer rejects the payment in the wallet, the order is cancelled and the stock returns.

The admin panel shows the store's wallet balance and its latest sales (`GET /api/admin/wallet/sales`), and can refund a paid order.

## API overview

The full request and response examples are in Scalar at `/scalar`.

| Area | Endpoints | Access |
|------|-----------|--------|
| Auth | `POST /api/auth/register`, `/login`, `/demo-login` | Public, rate limited |
| Products | `GET /api/products` (filters: `search`, `minPrice`, `maxPrice`, `inStock`, `categoryId`), `GET /{id}`, `POST`, `PATCH /{id}`, `DELETE /{id}`, `PATCH /{id}/restore`, `PATCH /{id}/restock` | Reads public, writes ADMIN |
| Categories | `GET`, `GET /{id}`, `POST`, `PATCH /{id}`, `DELETE /{id}`, `PATCH /{id}/restore` | Reads public, writes ADMIN |
| Users | `GET /api/users/me`; admin list, get, create, update, soft delete and restore | Authenticated; admin list |
| Cart | `GET /api/carts/user/{userId}`, add, update and remove items, clear, `PATCH /{id}/recover` | Authenticated |
| Orders | `POST` (create from cart, with the shipping address), `GET` (paginated; filters `status`, `minTotal`, `maxTotal`), `GET /{id}`, `GET /user/{userId}`, `PATCH /{id}/cancel`, `/ship`, `/deliver`, `POST /{id}/return` | Authenticated; ship and deliver are ADMIN |
| Returns | `PATCH /api/admin/orders/{id}/return/approve`, `/reject`, `/receive` | ADMIN |
| Payments | `POST /api/orders/{orderId}/payment`, `POST /api/payments/webhook` | Authenticated; webhook from the wallet |
| Admin | `GET /api/admin/metrics` (revenue, orders by status, best sellers, stock), `GET /api/admin/wallet/sales`, `POST /api/admin/orders/{orderId}/refund` | ADMIN |
| Health | `GET /health` | Public |

Rate limits are per IP, per minute: login and register 5, demo login 30, order creation 10 and restock 10. Going over returns `429` with `Retry-After`.

Errors use RFC 7807 `application/problem+json`.

## Configuration

Configuration comes from `.env` (see `.env.example`). Secrets have no default in the code or in `docker-compose.yml`; `.env.example` gives them public values for local use. Everything else has a harmless default.

| Variable | Required | Default | Description |
|----------|----------|---------|-------------|
| `DB_PASSWORD` | Yes | - | Database password |
| `JWT_SECRET` | Yes | - | JWT signing key, at least 32 characters |
| `DMH_CLIENT_SECRET` | For payments | - | The store's client secret in Digital Money House. Without it, the payment endpoint returns 503 |
| `DMH_WEBHOOK_SECRET` | No | - | When set, webhook calls must carry a valid `x-signature` |
| `DMH_WALLET_URL` | No | `http://localhost:4321` | Where the wallet frontend runs, for the storefront's "Mi billetera" link |
| `DMH_API_URL` | No | `http://host.docker.internal:8080/accounts-service` | Wallet API, through its gateway |
| `DMH_TOKEN_URL` | No | `http://host.docker.internal:8081/realms/digital-money-house/protocol/openid-connect/token` | Wallet's Keycloak token endpoint |
| `DMH_CLIENT_ID` | No | `mostrador` | The store's client id in the wallet |
| `APP_BASE_URL` | No | `http://localhost:8090` | Public URL of the store, used for the way back from the wallet |
| `DEMO_MODE` | No | `false` (`true` in `.env.example`) | Enables demo logins, demo accounts and the demo catalog |
| `APP_PORT` | No | `8090` | Host port for the API and storefront |
| `DB_PORT` | No | `5432` | Host port for Postgres (bound to localhost) |
| `DB_USER` | No | `user` | Database user |
| `JWT_EXPIRATION_HOURS` | No | `24` | Token lifetime |
| `CORS_ALLOWED_ORIGINS` | No | `http://localhost:3000,http://localhost:5173` | Origins allowed by CORS |
| `SHOW_SQL` | No | `false` | Log SQL statements |
| `FORWARD_HEADERS_STRATEGY` | No | `none` | Set to `native` only behind a reverse proxy, so the client IP (rate limits) comes from `X-Forwarded-For`. With `none`, a client cannot fake its IP |

## Testing

```bash
./mvnw test
```

About 150 tests cover:

- **Unit tests** for services and security (JWT, filters, rate limiting), with Mockito.
- **Controller tests** with `@WebMvcTest`.
- **Integration tests** for the full purchase flow on H2, including the payment webhook.
- **PostgreSQL integration tests** with Testcontainers. They run the Flyway migrations against a real database and check partial unique indexes and optimistic locking. They are skipped when Docker is not available.

The test run also exports the OpenAPI document to `target/openapi.json`, which the Postman generator uses.

## Project structure

```
src/main/java/com/lautarorisso/eCommerce_api/
├── controller/     REST endpoints
├── service/        Business rules: stock, carts, orders
├── payment/        Wallet gateway, webhook signature, payment flow, refunds
├── scheduler/      Order expiration (every minute), cart abandonment (every 6 h)
├── demo/           Sandbox accounts, catalog, reset job
├── security/       JWT, rate limiting, Spring Security configuration
├── exceptions/     Error handling (RFC 7807)
└── ...             DTOs, MapStruct mappers, JPA entities and repositories
src/main/resources/db/migration/   Flyway migrations V1–V7
frontend/                          Tienda storefront (Astro, plain JavaScript and CSS)
scripts/generate-postman.mjs       Postman collection generator
```

## Stack

| Layer | Technology |
|-------|-----------|
| Language and framework | Java 21, Spring Boot 4 |
| Security | Spring Security, JWT (jjwt) |
| Data | PostgreSQL 16 (H2 for tests), Spring Data JPA, Flyway |
| Mapping and validation | MapStruct, Jakarta Bean Validation |
| API docs | springdoc-openapi, Scalar |
| Storefront | Astro (static), plain JavaScript and CSS |
| Payments | Digital Money House (own wallet, Spring Cloud and Keycloak) |
| Build, tests and delivery | Maven, JUnit, Testcontainers, Docker Compose, GitHub Actions |

## Known limits

- This is a demo. Prices are placeholders in Argentine pesos, and product images are illustrations.
- Payments need a Digital Money House instance. Its money is not real: wallets are funded from test cards.
- Shipping generates a tracking number, but there is no carrier integration: an admin marks orders as delivered.
- The demo data is reset every 6 hours.

## Production

Nobody needs to deploy it to try it, but it is ready in case an online demo is wanted. `docker-compose.prod.yml` publishes no ports (traffic comes through a Cloudflare Tunnel), joins the wallet's network, caps the JVM heap, rotates logs and turns on the `prod` Spring profile ([`application-prod.properties`](src/main/resources/application-prod.properties): client IP from the tunnel's headers, JSON logs, no SQL logging, a small pool). It requires its own secrets in `.env.production`. See [docs/produccion.md](docs/produccion.md) (Spanish) and the wallet's [deploy guide](https://github.com/lautarorisso/digital-money-house/blob/main/deploy/README.md).

## License

[MIT](LICENSE)
