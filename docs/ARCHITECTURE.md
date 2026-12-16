# FarmDirect architecture

FarmDirect is a farm-to-consumer marketplace. Its React frontend talks to the API Gateway; business services own their data and communicate synchronously through Eureka-discovered OpenFeign clients or asynchronously through RabbitMQ.

```mermaid
flowchart LR
  Browser --> Frontend["React + Nginx"]
  Frontend --> Gateway["API Gateway :8080"]
  Gateway --> Auth["Auth Service :8085"]
  Gateway --> Farmer["Farmer Service :8081"]
  Gateway --> Consumer["Consumer Service :8082"]
  Gateway --> Product["Product Service :8083"]
  Gateway --> Order["Order Service :8084"]
  Gateway -. discovery .-> Eureka["Eureka :8761"]
  Auth --> AuthDB[("PostgreSQL auth_db")]
  Farmer --> FarmerDB[("PostgreSQL farmer_db")]
  Consumer --> ConsumerDB[("PostgreSQL consumer_db")]
  Product --> ProductDB[("MongoDB product_db")]
  Order --> OrderDB[("MySQL order_db")]
  Product -- "Feign: verify farmer" --> Farmer
  Order -- "Feign: validate consumer" --> Consumer
  Order -- "Feign: reserve/release stock" --> Product
  Order -- "Feign: update farmer rating" --> Farmer
  Order --> Outbox[("Transactional outbox")]
  Outbox --> Exchange["RabbitMQ direct exchange"]
  Exchange --> Queue["consumer.order-events"]
  Queue --> Consumer
```

## Service and data ownership

| Component | Responsibility | Owned data |
|---|---|---|
| Frontend | Marketplace, product detail, cart/checkout, authentication, and role-based dashboards | Browser token and cart state |
| API Gateway | Public route entry, JWT validation, role checks, identity-header sanitization, and service-key forwarding | None |
| Auth Service | Registration/login, BCrypt password hashes, JWT issuance, ownership-checked profile linking | PostgreSQL `auth_db` |
| Farmer Service | Farmer profiles, verification, ownership, and ratings | PostgreSQL `farmer_db` |
| Consumer Service | Consumer profiles and order-event deduplication | PostgreSQL `consumer_db` |
| Product Service | Listings, expiry state, and atomic/idempotent stock operations | MongoDB `product_db` |
| Order Service | Order lifecycle, idempotency, stock compensation coordination, and transactional outbox | MySQL `order_db` |
| Eureka Server | Service registry for application instances | None |
| RabbitMQ | Durable exchange/queues and dead-letter routing for lifecycle events | Queue state; current Kubernetes manifest has no broker PVC |

Compose runs separate PostgreSQL containers/databases for Auth, Farmer, and Consumer. Kubernetes runs one PostgreSQL server with three separately named databases (`auth_db`, `farmer_db`, `consumer_db`); they share a server and credential but remain separate databases. Order uses MySQL; Product uses MongoDB. Service code uses its own database and APIs for cross-service operations.

## Business workflow

1. A user registers as `FARMER` through Auth Service. The frontend creates the Farmer profile and links it to the account; Auth checks profile ownership before issuing a profile-bound token.
2. An `ADMIN` verifies the farmer. Unverified farmers cannot publish produce.
3. The farmer creates a product listing; Product Service verifies the farmer through Feign.
4. A consumer registers and links a Consumer profile. Public product routes support browsing and filtering.
5. The consumer places an order with an `Idempotency-Key`. Order Service validates the consumer over Feign and reserves each product in MongoDB using stable reservation IDs.
6. If a later item fails, Order Service releases already-reserved quantities with those same IDs. Repeating an uncertain reserve/release request is safe.
7. Farmers advance eligible orders through `PLACED -> CONFIRMED -> SHIPPED -> DELIVERED`. Consumers may cancel before shipment; each stock release records progress to make retries safe.
8. A consumer rates a delivered order. Order Service updates farmer ratings and persists one `FarmerRatedEvent` per farmer with the order mutation.
9. Order placement, cancellation, delivery, and rating lifecycle events are written to the MySQL outbox in the same transaction as the corresponding order change. The publisher retries until RabbitMQ confirms routing; the Consumer listener records unique event IDs.

## Synchronous communication

The Gateway routes `/auth/**`, `/farmers/**`, `/consumers/**`, `/products/**`, and `/orders/**` to services registered in Eureka. Product Service uses OpenFeign to check the farmer before creating listings. Order Service uses Feign for consumer validation, stock reserve/release, and farmer-rating updates. Feign clients include the internal service key; direct unauthenticated access to service HTTP routes is not intended.

Feign uses a 2-second connect timeout and 4-second read timeout. Order and Product services configure Resilience4j circuit breakers with a 10-call sliding window, at least five calls, a 50% failure threshold, a 10-second open interval, and a 6-second time limiter. Client fallbacks convert dependency failures into service-unavailable responses. Circuit-breaker/fallback behavior has been exercised; a slow-response timeout has not been separately fault-injected.

## Asynchronous communication

Order Service publishes through the durable direct exchange `farmdirect.orders`. Routing keys are `order.placed`, `order.cancelled`, `order.delivered`, and `farmer.rated`. The durable queue `consumer.order-events` is bound to all four keys. Rejected deliveries are dead-lettered to `farmdirect.orders.dlx` and `consumer.order-events.dlq` with routing key `order.dead`.

The publisher enables correlated publisher confirms and mandatory routing. An outbox row is marked published only after an ACK and no unroutable return. Failed publishes remain pending for the scheduled retry. A crash after broker confirmation but before the outbox update can redeliver the same event; delivery is at-least-once, not exactly-once. Consumer-side event-ID deduplication is therefore required.

## Authentication and authorization

Auth Service hashes passwords with BCrypt. `JWT_SECRET` is a Base64 HMAC key (minimum 32 decoded bytes); tokens are signed using HS256 and expire after one hour. The Gateway validates token signature and expiry, authorizes role-specific routes, strips client-supplied identity headers, and forwards identity claims from the validated token. Business services also require the shared `INTERNAL_SERVICE_KEY` on protected application requests; health probes are kept available for Kubernetes. Profile linking checks the owning email against the profile service.

Only FARMER/CONSUMER self-registration is allowed. On first startup, Auth Service reads `ADMIN_EMAIL` and `ADMIN_PASSWORD` from the Kubernetes Secret and creates one enabled ADMIN if none exists. A PostgreSQL advisory lock serializes concurrent bootstraps; existing accounts and passwords are never overwritten, and a conflicting non-admin email stops startup rather than promoting that user. Public ADMIN registration remains disabled. MongoDB currently has no authentication configured in the provided local deployment; do not expose it outside a trusted development network.

The ADMIN dashboard lists farmers (separating pending and verified profiles), consumers, products, and orders. All-order access uses `GET /orders/admin`, which is ADMIN-only at both the Gateway and Order Service controller. UI role checks are for presentation only; backend authorization remains authoritative.

Business services require the shared `INTERNAL_SERVICE_KEY` on application routes; health probes are exempt. The Gateway removes client-supplied identity and internal-key headers, validates the JWT, and injects identity from verified claims. Keep service ClusterIP endpoints private and treat the shared key as a privileged credential: direct access with the key is trusted service access, not an independent end-user JWT check.

## Resilience and consistency boundaries

An order coordinates remote inventory calls without holding a database transaction open. It compensates completed stock reservations if a later line or order save fails. Stable idempotency and reservation IDs handle retries, while cancellation stores per-item release progress. The order and its outbox records are atomic within MySQL; cross-service inventory remains a saga/compensation workflow rather than a distributed transaction. A failed compensation is logged and requires reconciliation.

## Related documentation

- [Quickstart](../QUICKSTART.md) — prerequisites and shortest setup path.
- [Deployment](DEPLOYMENT.md) - official Minikube-only deployment details.
- [Environment reference](ENVIRONMENT.md) — full variable/key inventory.
- [Troubleshooting](TROUBLESHOOTING.md) — common local and Kubernetes failures.
