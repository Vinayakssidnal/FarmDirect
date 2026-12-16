# API quick reference

Use the API Gateway as the only public backend API. In Docker Compose its host URL is `http://localhost:8080`. In Kubernetes, use the Gateway port-forward at `http://localhost:30080`, or the temporary URL printed by `minikube service api-gateway -n farmdirect --url`; keep the port-forward/tunnel running.

## Authentication

`POST /auth/register` body: `{"email":"...","password":"at-least-8-chars","role":"FARMER|CONSUMER"}`. `POST /auth/login` takes email/password. Both return `accessToken`, `tokenType`, `expiresIn`, `role`, and `email`. Send `Authorization: Bearer <accessToken>` to protected routes. ADMIN cannot self-register. The initial administrator is created from `ADMIN_EMAIL` and `ADMIN_PASSWORD` during Auth Service startup only if no administrator exists; bootstrap never changes an existing account. The gateway returns 401 for missing/invalid credentials and 403 when the role or profile ownership does not match.

The UI profile workflow calls the matching `POST /farmers` or `POST /consumers` using the new account token, then `POST /auth/profile` with `{"profileId":123}`. This returns a token bound to that service profile. Do not call profile-link directly outside the gateway.

| Method | Path | Purpose |
|---|---|---|
| POST | `/farmers` | Register own farmer profile (FARMER) |
| GET | `/farmers?district=` | Public farmer browse |
| GET | `/farmers/{id}` | Farmer details and rating |
| PUT | `/farmers/{id}` | Update own farmer profile |
| PUT | `/farmers/{id}/verify` | Verify farmer (ADMIN only) |
| PUT | `/farmers/{id}/rating?value=1..5` | Internal order-service rating call; direct gateway access is denied |
| POST | `/consumers` | Register own consumer profile (CONSUMER) |
| GET | `/consumers` | List consumer profiles (ADMIN) |
| PUT | `/consumers/{id}` | Update own consumer profile (CONSUMER) |
| GET | `/consumers/{id}` | Own profile (CONSUMER) or ADMIN |
| POST | `/products` | Create listing for own profile (verified farmer required); optional `description` |
| GET | `/products?category=&farmerId=` | Browse listings |
| GET | `/products/{id}` | Product details |
| PUT | `/products/{id}` | Edit listing metadata (inventory is not overwritten) |
| PATCH | `/products/{id}/stock` | Add positive stock quantity |
| DELETE | `/products/{id}` | Soft-archive own listing |
| PUT | `/products/{id}/reserve?quantity=&reservationId=` | Internal order workflow; called by Order Service with its internal service key; ADMIN only if routed through the Gateway |
| PUT | `/products/{id}/release?quantity=&reservationId=` | Internal compensation/cancellation; called by Order Service with its internal service key; ADMIN only if routed through the Gateway |
| POST | `/orders` | Place for own consumer profile (CONSUMER); requires a unique `Idempotency-Key` header |
| GET | `/orders?consumerId=` | Own order history (CONSUMER) or ADMIN |
| GET | `/orders/admin` | List all orders (ADMIN only) |
| GET | `/orders/{id}` | Order owner, participating farmer, or ADMIN |
| GET | `/orders/farmer/{farmerId}` | Own incoming orders (FARMER through the Gateway) |
| PUT | `/orders/{id}/cancel` | Cancel own eligible order (CONSUMER) |
| PUT | `/orders/{id}/status?value=` | Advance an order containing own produce (FARMER) |
| PUT | `/orders/{id}/rate?value=&review=` | Rate and optionally review own order after delivery (CONSUMER) |

Product create/update requests accept an optional `description`; product responses include it when present. Farmer and Consumer registration/profile updates and Product/Order operations use JSON DTOs declared in their service packages. Stock addition uses a positive `quantity` in the request body. Errors use the shared `ApiError` structure: timestamp, HTTP status, error, message, and validation details.

## Request examples

Register a Farmer or Consumer Auth account (password length 8–72); the returned token is used to create the corresponding owned profile and then call `/auth/profile`:

```json
{"email":"buyer@example.invalid","password":"<private-password>","role":"CONSUMER"}
```

The FARMER profile request does not accept an owner email; the service associates it with the authenticated account:

```json
{"name":"Example Farm","phone":"5551234567","village":"North Field","district":"Example District","farmType":"ORGANIC"}
```

Create the Consumer profile with the matching authenticated account email:

```json
{"name":"Example Buyer","email":"buyer@example.invalid","phone":"5551234567","address":"10 Market Road","city":"Example City"}
```

Create a product with the farmer's linked profile ID. Product creation succeeds only for an active, verified farmer:

```json
{"farmerId":12,"name":"Tomatoes","description":"Field grown","category":"Vegetables","pricePerKg":4.50,"quantity":30,"harvestDate":"2026-12-01","shelfLifeDays":7}
```

Add to an existing listing's stock with the farmer's owner token:

```json
{"quantity":5}
```

Place an order using the consumer profile ID, a payment mode from the `PaymentMode` enum, and one or more items:

```json
{"consumerId":23,"paymentMode":"COD","items":[{"productId":"<product-id>","quantity":1.5}]}
```

Each order item requires a nonblank product ID and positive quantity. The server derives the order's delivery address from the linked consumer profile. Farmer order status changes use `PUT /orders/{id}/status?value=CONFIRMED|SHIPPED|DELIVERED`; rating uses `PUT /orders/{id}/rate?value=1..5&review=<optional-review>` and is accepted only after delivery. Cancellation is permitted only while the order remains eligible under its lifecycle rules.

The order service derives stable product reservation IDs from the idempotency key and product ID. Reusing the same key and identical order body returns the original order; reusing it for different order data returns 409. Clients should retain the key when retrying an uncertain request and use a new key after changing the basket. Reserve/release endpoints also require a `reservationId`; those internal endpoints are protected by the service-to-service key and are not intended for public clients.
