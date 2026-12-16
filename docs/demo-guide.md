# FarmDirect practical demonstration guide

This guide explains how to start, demonstrate, troubleshoot, and safely stop the FarmDirect application. It uses the Minikube profile (`minikube`), namespace (`farmdirect`), manifests and routes in this repository. Commands use PowerShell 7 and work on Windows, macOS, and Linux. All Kubernetes commands explicitly select `--context=minikube`.

**Data and availability safety:** startup and inspection commands below are read-only except `minikube start` when the existing profile is stopped, which starts that profile. The resilience demonstration intentionally scales Product Service to zero temporarily; it causes a planned application outage and must only be run during a planned demonstration when the demonstration operator approves. Do not run cleanup/reset commands. Never display `.env`, Secret values, passwords, JWTs, or private keys.

## 1. Project startup

### 1.1 Start Docker Desktop and open PowerShell

Start Docker Engine and wait until it is running. Docker Desktop can provide Docker Engine on Windows/macOS; Linux can use its installed Docker Engine. This project uses Minikube for Kubernetes, not Docker Desktop Kubernetes.

Open a PowerShell 7 terminal (Windows, macOS, or Linux) at the cloned repository root:

```powershell
Get-Location
Test-Path .\README.md
```

`Get-Location` should show the directory containing `README.md`, and `Test-Path` should return `True`. All paths below are relative to this checkout; no machine-specific project path is required.

Check Docker Engine and Minikube profile state:

```powershell
docker info
minikube status -p minikube
```

`docker info` checks that Docker Engine is reachable; it prints environment details, not credentials. `minikube status` reports the existing profile. If Docker is unavailable, open Docker Desktop and wait for Engine readiness. If the profile is stopped, start the existing profile with the configured resources; this does not recreate it:

```powershell
minikube start -p minikube --driver=docker --cpus=4 --memory=6144 --disk-size=30g
```

This command may start the stopped cluster and therefore changes runtime availability. Success reports the profile running and Kubernetes components ready. If it fails, inspect `minikube status -p minikube` and `docker info`, then resolve the reported Docker/resource issue. Do not delete/recreate the profile or lower its resource settings as a workaround.

### 1.2 Check the node and all FarmDirect resources

```powershell
kubectl --context=minikube get nodes -o wide
kubectl --context=minikube get deployments,pods,services,pvc -n farmdirect -o wide
```

```powershell
kubectl --context=minikube get pods -n farmdirect
```

These are read-only inventory commands. The node should be `Ready`. The namespace should contain 12 Deployments: API Gateway, Auth, Consumer, Eureka, Farmer, Frontend, MongoDB, MySQL, Order, PostgreSQL, Product, and RabbitMQ. In the normal demo state each should show `1/1`; all Pods should be `Running` and Ready; Services should have cluster IPs/endpoints; `postgres-data`, `mongo-data`, and `mysql-data` should be `Bound` (2Gi each in the checked-in PVC manifests). If resources are not ready, inspect `kubectl --context=minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp`, then replace `POD_NAME` below with a Pod name from the inventory and run `kubectl --context=minikube describe pod -n farmdirect 'POD_NAME'`. Do not delete pods, PVCs, or databases as a first response.

Wait for each existing Deployment to report its rollout ready:

```powershell
$deployments = (kubectl --context=minikube get deployments -n farmdirect -o json | ConvertFrom-Json).items
foreach ($deployment in $deployments) {
    kubectl --context=minikube rollout status "deployment/$($deployment.metadata.name)" -n farmdirect --timeout=360s
}
```

This only observes readiness. Success prints that each Deployment successfully rolled out; all 12 should complete. If a rollout times out, use `get pods`, `describe pod`, and recent logs to diagnose instead of restarting or deleting resources.

### 1.3 Start access tunnels and open the frontend

Use a separate PowerShell window for each tunnel and leave both windows open:

```powershell
minikube service frontend -n farmdirect --url
```

```powershell
minikube service api-gateway -n farmdirect --url
```

Each command starts a local Minikube service tunnel and prints a temporary URL. The tunnel window must remain open because it carries browser/API traffic to the cluster; closing it makes that URL unavailable. The first URL is for the **frontend only**; it serves the React HTML page. Do not assign it to `$gateway`. The second URL is for the **API Gateway**. If a tunnel fails, verify the relevant Service with `kubectl --context=minikube get service frontend api-gateway -n farmdirect` and use the fixed port-forwards below.

Open the frontend URL printed by the first command. Use the Gateway URL printed by the second command as `$gateway` in the PowerShell examples below. Tunnel ports can change when restarted; use the new printed URLs. Frontend Nginx proxies `/api` requests to the internal API Gateway.

Alternative tunnels, each in its own terminal, use fixed local ports:

```powershell
kubectl --context=minikube -n farmdirect port-forward service/frontend 30081:80
```

```powershell
kubectl --context=minikube -n farmdirect port-forward service/api-gateway 30080:8080
```

```powershell
kubectl --context=minikube -n farmdirect port-forward service/eureka-server 8761:8761
```

```powershell
kubectl --context=minikube -n farmdirect port-forward service/rabbitmq 15672:15672
```

Then use `http://localhost:30081` for the frontend, `http://localhost:30080` for the Gateway, `http://localhost:8761` for Eureka, and `http://localhost:15672` for RabbitMQ. Keep the corresponding port-forward terminals running. If a local port is occupied, use the matching `minikube service ... --url` tunnel instead. Before running any `$gateway` command, assign the Gateway URL, for example `$gateway = 'http://localhost:30080'`. A URL printed for the frontend (such as `http://127.0.0.1:54986`) is not a Gateway URL: `/actuator/health` and `/products` on that frontend URL return the app's HTML page. A placeholder such as `'<paste-url-here>'` is instructional text and is not a usable URL.

For the fixed-port OpenFeign demonstration later in this guide, start this in its own PowerShell window and leave it running:

```powershell
kubectl --context=minikube -n farmdirect port-forward service/api-gateway 38080:8080
```

In the second PowerShell window, set `$gateway = 'http://127.0.0.1:38080'`. If port 38080 is already occupied, choose another unused local port in the port-forward command and update `$gateway` to match. HTTP `000`, connection refused, or an invalid-URI error means the tunnel is unavailable or `$gateway` is unset/invalid; it is not an application HTTP response.

### 1.4 Complete browser demonstration using the local Vite frontend

This flow uses the local React development server with the existing API Gateway. It does not start or change backend services, databases, images, or Kubernetes workloads. Keep the Gateway port-forward running in its own PowerShell window. The local Vite proxy is configured in `frontend/vite.config.ts` to forward `/api/*` to `http://127.0.0.1:38081` and remove the `/api` prefix. The frontend API client continues to request paths such as `/products` and attaches the stored JWT as an `Authorization: Bearer` header when signed in.

If the Gateway is not already available at port 38081, start this from one PowerShell window at the repository root and leave it open:

```powershell
kubectl --context=minikube -n farmdirect port-forward service/api-gateway 38081:8080
```

In a second PowerShell window, start the frontend:

```powershell
Set-Location frontend
npm run dev -- --port 5173
```

Open **http://localhost:5173/**. Keep the Vite terminal open. If Vite reports that port 5173 is occupied and selects another port, open the exact URL it prints; the API proxy still targets port 38081. The Gateway tunnel must also remain open for API requests.

Frontend routes are `/login`, `/dashboard`, `/account`, `/orders`, and `/system-demo`. Use the navigation links during the demo; protected routes redirect or deny access according to the signed-in role. `/system-demo` is ADMIN-only. `/account` is the dedicated profile page, while `/orders` retains the existing My Orders destination and behavior.

#### Browser demonstration sequence

1. **Marketplace:** Open `/` and wait for the live catalogue. Search by product or farmer name, choose a category, and open a product detail. The list comes from `GET /products` through the Gateway; no mock catalogue is used. Add to basket only for a checkout demonstration. Checkout creates a real order and reserves stock, so use an approved demo consumer and a product with sufficient available stock.
2. **Login and role landing:** Open **Sign in**. Enter the existing account credentials directly into the form; obtain the ADMIN password privately from the approved credential source. Never print or paste `.env`, a password, or a JWT. A successful login displays **Login successful**. Users land at **Dashboard** by default; an explicit protected-route `next` destination may override this. ADMIN can open **System Demonstration** from the role navigation.
3. **ADMIN system demonstration:** From **System Demonstration**, select **Refresh checks**. The page makes read-only Gateway requests for health and the Farmer, Consumer, Product, and ADMIN Order APIs. An ADMIN response from `GET /orders/admin` shows loaded order data and confirms authorized access. Select **Test unauthenticated request** to send `GET /orders/admin` without the session token; expect the actual HTTP 401 alert while the ADMIN session remains intact.
4. **OpenFeign demonstration:** On the same ADMIN page, select **Check farmer #…** for a listed farmer. This read-only action calls Product Service's `GET /products/farmers/{farmerId}/eligibility`; Product Service invokes Farmer Service through `FarmerClient`. The page shows the real result. If requested, use the Product and Farmer Service logs to show their matching diagnostic ID; the browser does not fabricate or display a correlation ID.
5. **FARMER authorization and account:** Sign out, sign in with an existing FARMER account, then open **My account**. Review the profile and verification state. Select **Test ADMIN-only access**; the read-only `GET /orders/admin` request should return HTTP 403, show the access-denied alert, and leave the FARMER signed in. Use the existing farmer dashboard for listings and orders.
6. **CONSUMER account and orders:** Sign out, sign in with an existing CONSUMER account, then open **My account** to review the consumer profile and address. Browse the Marketplace, and use **My orders** for the existing order view. Keep My Orders behavior unchanged. Any checkout creates live order data and changes product stock; only perform it as an approved demonstration using an appropriate demo account/product.
7. **Administrator management:** Use **Dashboard** for existing admin management features. **My account** is a separate informational account page for ADMIN; the admin dashboard and System Demonstration remain separate destinations.
8. **Finish:** Sign out, stop Vite with Ctrl+C in its terminal, and stop only the Gateway port-forward with Ctrl+C in its terminal when the demo is finished. No namespace, Deployment, PVC, or database cleanup is needed.

#### Status interpretation and latest local verification

The System Demonstration page labels **Eureka**, **Auth Service health**, **RabbitMQ**, and **Database/PVC persistence** as `UNKNOWN` because the current Gateway does not expose safe read-only status endpoints for those checks. Do not present `UNKNOWN` as `UP`; use the deployment/database/event sections of this guide for their terminal evidence.

On 3 December 2026, the Vite-to-Gateway path at `127.0.0.1:38081` returned HTTP 200 for Gateway health and the Product catalogue (11 products), and HTTP 401 for unauthenticated `GET /orders/admin`. The configured ADMIN login returned HTTP 200 and its token was accepted by the protected ADMIN orders endpoint; an incorrect password returned HTTP 401. A Vite production build passed. Automated frontend test results are listed by run in [TEST-RESULTS.md](TEST-RESULTS.md); perform role-specific browser actions during the demonstration and report the status actually shown.

## 2. Minikube deployment

### 2.1 Show Minikube, Deployment, Pod, Service, and PVC state

```powershell
minikube status -p minikube
kubectl --context=minikube get nodes
kubectl --context=minikube get deployments -n farmdirect -o custom-columns=NAME:.metadata.name,READY:.status.readyReplicas,DESIRED:.spec.replicas
kubectl --context=minikube get pods -n farmdirect -o wide
kubectl --context=minikube get services,endpoints -n farmdirect
kubectl --context=minikube get pvc -n farmdirect
```

These commands only inspect status. Expected: Minikube and its node are running/Ready; 12 Deployments are `1` ready of `1` desired; Pods are `Running`/Ready; Services have endpoints; the three database claims are `Bound`. If an endpoint is empty, check its matching Pods and labels with `describe service` and `get pods --show-labels`.

Explain the Kubernetes objects: a **Deployment** declares the desired number and version of Pods; a **Pod** runs a service container; a **Service** gives matching Pods a stable cluster DNS name and port; a **PVC** requests persistent storage mounted by the database Pod; **Minikube** provides the local Kubernetes cluster used for this evaluation. The eight application workloads are seven Java services (including Eureka) plus Frontend; the remaining four Deployments run PostgreSQL, MongoDB, MySQL, and RabbitMQ.

### 2.2 Show frontend, Gateway, and Eureka

```powershell
$gateway = 'http://127.0.0.1:30080' # use the current Gateway tunnel URL
Invoke-RestMethod "$gateway/actuator/health"
Invoke-RestMethod "$gateway/products"
```

Use the Gateway Service tunnel/port-forward URL for `$gateway`, never the Frontend URL. The health GET should return Gateway JSON with `status: UP`; the product GET should return a JSON product collection. Eureka is a ClusterIP Service, so `localhost:8761` is not exposed by default. In a separate terminal, run `kubectl --context=minikube -n farmdirect port-forward service/eureka-server 18761:8761` and query `Invoke-RestMethod 'http://127.0.0.1:18761/eureka/apps' -Headers @{ Accept = 'application/json' }`. Keep each port-forward running while using its URL. These are read-only HTTP GETs. A connection failure usually means the tunnel is closed or the service is not ready; check Service endpoints and recent pod events.

Relevant implementation: [Kubernetes application manifests](../k8s/apps.yaml), [database and PVC manifests](../k8s/databases/storage.yaml), [RabbitMQ manifest](../k8s/messaging/rabbitmq.yaml), and [Minikube deployment guide](DEPLOYMENT.md).

**Key explanation:** “Minikube runs the whole system in the `farmdirect` namespace. Deployments keep the desired replicas running, Services provide stable in-cluster addresses, and database PVCs preserve database files when a Pod is replaced. The frontend and Gateway are the only NodePort services; business services are internal.”

## 3. Database-per-service

### 3.1 Explain ownership

| Service | Owned database | Technology | Kubernetes connection |
|---|---|---|---|
| Auth Service | `auth_db` | PostgreSQL | `postgres:5432` |
| Farmer Service | `farmer_db` | PostgreSQL | `postgres:5432` |
| Consumer Service | `consumer_db` | PostgreSQL | `postgres:5432` |
| Product Service | `product_db` | MongoDB | `mongodb:27017` |
| Order Service | `order_db` | MySQL | `mysql:3306` |

Each service owns its schema, repositories, and data. Kubernetes runs one PostgreSQL server for three separate logical databases; sharing the server does not share tables or database ownership. Services communicate through APIs/events, not by reading another service's database. PostgreSQL credentials are environment/Secret configured; never print their values.

Configuration is visible in each service `application.yml` and [the Kubernetes ConfigMap](../k8s/configmaps/services.yaml). PostgreSQL's `POSTGRES_DB` is `farmer_db`; the initialization ConfigMap creates `consumer_db` and `auth_db`. [PostgreSQL manifests](../k8s/databases/postgres.yaml) mount `postgres-data`; MongoDB and MySQL mount their own PVCs as declared in [storage.yaml](../k8s/databases/storage.yaml).

### 3.2 Safe read-only database evidence

The following commands run read-only queries inside the existing database Pods. They do not show credentials or modify rows.

```powershell
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d postgres -c "SELECT datname FROM pg_database WHERE datistemplate = false ORDER BY datname;"
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d farmer_db -c 'SELECT count(*) AS farmers FROM farmers;'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c 'SELECT count(*) AS consumers FROM consumers;'
kubectl --context=minikube exec -n farmdirect deployment/mongodb -- mongosh --quiet product_db --eval 'db.products.countDocuments({})'
kubectl --context=minikube exec -n farmdirect deployment/mysql -- sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -e "SELECT COUNT(*) FROM order_db.orders;"'
```

### Show all service-owned tables and collections

Run these read-only commands separately from the database-count commands. PostgreSQL has three service-owned databases; MongoDB uses a collection rather than SQL tables:

```powershell
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d auth_db -c '\dt'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d farmer_db -c '\dt'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c '\dt'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d farmer_db -c 'SELECT id, name, district, verified, active FROM farmers ORDER BY id;'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c 'SELECT id, name, city FROM consumers ORDER BY id;'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c 'SELECT event_id, order_id, occurred_at FROM processed_order_events ORDER BY occurred_at;'
kubectl --context=minikube exec -n farmdirect deployment/mysql -- sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "SHOW TABLES FROM order_db;"'
kubectl --context=minikube exec -n farmdirect deployment/mongodb -- mongosh --quiet product_db --eval 'show collections'
```

Expected SQL tables: `auth_db.auth_users`; `farmer_db.farmers`; `consumer_db.consumers` and `consumer_db.processed_order_events`; and the Order Service tables in `order_db` (typically `orders`, `order_items`, and `order_outbox`). MongoDB's Product Service collection is `products`. The row examples show selected non-secret fields; do not use `SELECT *` on `auth_users`, because it includes password hashes.

### Display every data row (read-only)

These queries return every row and column from the listed business tables/collection. The Auth query remains limited to safe columns because `auth_users` includes password hashes; do not use `SELECT *` on that table. Treat full-row output as private project data and do not share it publicly.

```powershell
# Auth Service: all account rows, without password hashes
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d auth_db -c 'SELECT id, email, role, profile_id, enabled FROM auth_users ORDER BY id;'

# Farmer Service: all columns and rows
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d farmer_db -c 'SELECT * FROM farmers ORDER BY id;'

# Consumer Service: all columns and rows in both tables
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c 'SELECT * FROM consumers ORDER BY id;'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c 'SELECT * FROM processed_order_events ORDER BY occurred_at;'

# Order Service: all columns and rows in all three tables
kubectl --context=minikube exec -n farmdirect deployment/mysql -- sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "SELECT * FROM order_db.orders ORDER BY id; SELECT * FROM order_db.order_items ORDER BY id; SELECT * FROM order_db.order_outbox ORDER BY id;"'

# Product Service: all columns and rows in the products collection
kubectl --context=minikube exec -n farmdirect deployment/mongodb -- mongosh --quiet product_db --eval 'db.products.find({}).sort({_id:1}).forEach(printjson)'
```

These are `SELECT`/Mongo `find` operations only. Long tables may wrap or paginate in your terminal; increase the terminal buffer or redirect the results to a local file if needed. The Auth query intentionally avoids `password_hash`; never print or share password hashes, credentials, tokens, or Kubernetes Secret values.

`kubectl exec` runs the database client inside the matching Pod. PostgreSQL lists the logical DB names, then each profile count is queried in its own DB. MongoDB reports product-document count. MySQL reports order-row count; the password is read from the container environment for the client invocation and is not echoed as a query result. Expected from the documented live snapshot: `auth_db`, `consumer_db`, and `farmer_db` are listed; Farmer count 4; Consumer count 6; Mongo product count 10; MySQL order count 1. Counts can change after additional legitimate demo registrations/orders; do not treat these snapshot counts as fixed requirements. If a table/collection or client is unavailable, confirm the database Pod is Ready and review its logs without printing Secret values.

**Key explanation:** “The services do not share a schema. Auth, Farmer, and Consumer use distinct PostgreSQL databases on one server; Product owns its Mongo collection and Order owns its MySQL tables. PVCs persist the database storage, while HTTP/Feign and RabbitMQ carry cross-service information.”

## 4. Service communication

### 4.1 Synchronous communication through OpenFeign

The exact service-discovery Feign clients and calls are:

| Caller/client | Discovered service request | Invoking operation | State effect |
|---|---|---|---|
| Auth Service `FarmerOwnershipClient` | `GET /farmers/{id}/owned-by?email=...` | `POST /auth/profile` for a FARMER account | Links the profile in Auth DB after ownership validation |
| Auth Service `ConsumerOwnershipClient` | `GET /consumers/{id}/owned-by?email=...` | `POST /auth/profile` for a CONSUMER account | Links the profile in Auth DB after ownership validation |
| Product Service `FarmerClient.getFarmer` | `GET /farmers/{id}` | `POST /products` | Validates farmer; successful request creates a Mongo product |
| Product Service `FarmerClient.getFarmerForEligibility` | `GET /farmers/{id}` with diagnostic ID header | `GET /products/farmers/{farmerId}/eligibility` (ADMIN) | Read-only eligibility check; no product record or stock changes |
| Product Service `FarmerClient.listFarmers` | `GET /farmers` | `ProductDemoDataInitializer` at application startup | Startup seeding may insert Mongo products; not an API GET workflow |
| Order Service `ConsumerClient` | `GET /consumers/{id}` | `POST /orders` | Validates consumer/address before creating an order |
| Order Service `ProductClient.reserve` | `PUT /products/{id}/reserve?quantity=...&reservationId=...` | `POST /orders` | Decrements Mongo stock |
| Order Service `ProductClient.release` / `releaseLegacy` | `PUT /products/{id}/release...` | Failed-order compensation or `PUT /orders/{id}/cancel` | Restores Mongo stock |
| Order Service `FarmerClient` | `PUT /farmers/{id}/rating?value=...` | `PUT /orders/{id}/rate` after delivery | Updates Farmer rating |

The standard OpenFeign timeouts are a 2-second connect timeout and 4-second read timeout. Order placement uses an `Idempotency-Key`; the derived reservation ID makes repeat reservation requests safe. When a later item fails, Order Service releases earlier reservations. This is a compensating workflow, not a distributed transaction. Circuit-breaker fallbacks produce a controlled service-unavailable response.

**Read-only demonstration endpoint:** `GET /products/farmers/{farmerId}/eligibility` is an ADMIN-only Gateway route. Product Service calls `FarmerClient.getFarmerForEligibility`, which invokes Farmer Service `GET /farmers/{id}` with an internally generated `X-FarmDirect-Diagnostic-Id`. The result contains only `farmerId` and `eligible`; the service does not write MongoDB or change stock. Ordinary catalogue GETs still do not invoke Feign.

`ProductDemoDataInitializer` calls `FarmerClient.listFarmers()` at application startup when demo seeding is enabled, then may insert seed products. It is not a read-only API demonstration; do not restart Product Service to invoke it.

**LIVE VERIFIED 2026-12-03:** the rebuilt Gateway, Product Service, and Farmer Service images were loaded and rolled out to the existing Minikube deployment. Pod image IDs matched the freshly built image config IDs. Through the Gateway, the diagnostic GET returned HTTP 401 without a token and HTTP 200 with the configured ADMIN login; the response was `{"farmerId":1,"eligible":true}`. Product Service and Farmer Service logs each recorded the same generated diagnostic correlation ID, proving the deployed OpenFeign request reached Farmer Service. Existing product inventory count remained 10 and its ID/quantity/status snapshot hash was unchanged; the one existing order and its snapshot hash were also unchanged. No product, order, account, stock, database schema, PVC, or Secret was modified.

The catalogue request below is safe but does **not** prove OpenFeign communication:

```powershell
$gateway = '<current-Gateway-tunnel-URL>'
Invoke-RestMethod "$gateway/products"
```

Use the ADMIN-only read-only endpoint below for the Feign demonstration. Do not use product creation for this evaluation step; the GET path provides the same synchronous Product→Farmer call without changing application data.

```powershell
# Terminal 1: run this command and keep the window open.
kubectl --context=minikube port-forward service/api-gateway 38080:8080 -n farmdirect
```

Wait until Terminal 1 prints `Forwarding from 127.0.0.1:38080 -> 8080`. Then run the rest in **Terminal 2**, in the same PowerShell session:

Set the Gateway URL, farmer ID, and verify health. Health must report `UP`; if it does not, stop and check Terminal 1:

```powershell
$gateway = 'http://127.0.0.1:38080'
$farmerId = 1
$health = Invoke-RestMethod "$gateway/actuator/health" -TimeoutSec 10
$health.status
```

Enter the ADMIN email and password. PowerShell pauses at `Read-Host` for each value; the secure password prompt does not echo your typing:

```powershell
$adminEmail = Read-Host 'ADMIN email'
$adminPasswordSecure = Read-Host 'ADMIN password' -AsSecureString
$adminPassword = [System.Net.NetworkCredential]::new('', $adminPasswordSecure).Password
if ([string]::IsNullOrWhiteSpace($adminEmail) -or [string]::IsNullOrWhiteSpace($adminPassword)) { throw 'ADMIN credentials are required.' }
```

Check unauthenticated access (expected `HTTP Status: 401`), then log in, clear credential variables, and call the read-only endpoint:

```powershell
curl.exe -s -o NUL -w "HTTP Status: %{http_code}`n" "$gateway/products/farmers/$farmerId/eligibility"
$login = Invoke-RestMethod -Method Post -Uri "$gateway/auth/login" `
  -ContentType 'application/json' `
  -Body (@{ email = $adminEmail; password = $adminPassword } | ConvertTo-Json -Compress)
$adminPasswordSecure = $null
$adminEmail = $null
$adminPassword = $null
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
Invoke-RestMethod -Method Get -Uri "$gateway/products/farmers/$farmerId/eligibility" -Headers $headers
```

The ADMIN response should contain `farmerId` and `eligible` (the recorded live response was `farmerId=1, eligible=true`). A request without `Authorization` should return HTTP 401. Do not print `$login`, `$headers`, or the token. To confirm both sides of the Feign call, inspect only the diagnostic messages:

```powershell
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m | Select-String 'farmer eligibility Feign check'
kubectl --context=minikube logs deployment/farmer-service -n farmdirect --since=10m | Select-String 'Received farmer eligibility diagnostic request'
```

The generated `diagnosticId` must match in both services. The Gateway removes any caller-supplied diagnostic ID before forwarding; Product Service generates the ID for the Feign request.

Inspect service logs after an approved product creation:

```powershell
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/farmer-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/consumer-service -n farmdirect --since=10m
```

These commands read recent logs. Product Service is the source expected to log the validated farmer response; do not assume Farmer Service logs every GET. In the final live audit, recent Product and Farmer logs contained no request-level evidence. If logging is quiet, an approved successful product response plus its matching Product Service validation log and a Farmer Service read-only access record (if enabled) are useful evidence. Eureka registration alone does not prove that a Feign call occurred.

Source: [Product FarmerClient](../product-service/src/main/java/com/farmdirect/product/client/FarmerClient.java), [Order clients](../order-service/src/main/java/com/farmdirect/order/client), [OrderService](../order-service/src/main/java/com/farmdirect/order/service/OrderService.java), and [Feign timeouts](../order-service/src/main/resources/application.yml).

### 4.2 Asynchronous communication through RabbitMQ

Order Service writes lifecycle events to its MySQL outbox in the same transaction as the associated order transition. A scheduled publisher polls pending rows, serializes JSON, publishes with correlated confirmation and mandatory routing, then marks the row published only after broker ACK and successful routing. A broker ACK followed by a process crash before the DB update can cause a duplicate; therefore delivery is at-least-once.

| Role | Actual name/configuration |
|---|---|
| Direct exchange | `farmdirect.orders` (durable) |
| Main queue | `consumer.order-events` (durable) |
| Routing keys | `order.placed`, `order.cancelled`, `order.delivered`, `farmer.rated` |
| Consumer | Consumer Service `OrderEventListener`, `@RabbitListener(queues = "consumer.order-events")` |
| Dead-letter exchange | `farmdirect.orders.dlx` (durable direct exchange) |
| Dead-letter queue | `consumer.order-events.dlq` |
| Dead-letter routing key | `order.dead` |

The Consumer listener persists each `eventId` in its own `consumer_db.processed_order_events`; repeated IDs are ignored, making processing idempotent. Current event types include `OrderPlacedEvent`, `OrderCancelledEvent`, `OrderDeliveredEvent`, and `FarmerRatedEvent`.

#### Show RabbitMQ queues in the browser

RabbitMQ's Management UI is a separate browser page, not part of the FarmDirect frontend. Start this port-forward in a separate PowerShell window and leave it running:

```powershell
kubectl --context=minikube -n farmdirect port-forward service/rabbitmq 15672:15672
```

Open `http://127.0.0.1:15672` and sign in with the RabbitMQ username and password from your private local configuration. Do not put credentials in screenshots, recordings, or shared Postman collections. Select **Queues and Streams**, then open `consumer.order-events` to show its ready/unacknowledged message counts and active consumer. Also show `consumer.order-events.dlq` and the **Exchanges** tab entries `farmdirect.orders` and `farmdirect.orders.dlx`. The **Bindings** view shows which routing keys connect the exchange to each queue.

The project does not currently designate a specific demo consumer account or product. Use a dedicated CONSUMER login you control (seeded consumer profiles are not necessarily login accounts), and choose a product that is currently visible and available in the live Marketplace with enough stock for quantity 1. Do not assume Merchi or the previously recorded product ID is present; confirm the listing in the Marketplace before the demo. Keep the account credentials private.

To reliably show a message waiting in the UI without stopping Consumer Service, create a temporary observer queue that receives a copy of the real `order.placed` event. In **Queues and Streams → Add a new queue**, create `farmdirect.demo.order-placed` as a transient, non-auto-delete queue. Then open **Exchanges → `farmdirect.orders` → Bindings → Add binding**, select `farmdirect.demo.order-placed` as the destination queue, and set routing key to `order.placed`. This adds a temporary binding; it does not replace or change the application's `consumer.order-events` queue or its bindings.

Now sign in to the Consumer frontend with that dedicated account and place one order for the confirmed product at quantity 1. **This creates a real order and reserves product stock.** Do not use an existing customer's order for this step. Refresh the Management UI and open `farmdirect.demo.order-placed`; its **Ready** count should show the captured event copy. The normal `consumer.order-events` queue may already show `Ready = 0` because Consumer Service consumes its copy promptly. If you inspect the message body with **Get messages**, select the requeue option so it remains available for the demonstration. Treat the body as private data; do not expose it in screenshots.

After the demonstration, remove only the temporary `farmdirect.demo.order-placed` queue in the Management UI. RabbitMQ removes its temporary binding with the queue. Do not delete or purge `consumer.order-events` or `consumer.order-events.dlq`. Show the Order Service publish log, Consumer Service consume log, and matching row in `consumer_db.processed_order_events` as evidence the application queue delivered and processed the same event. This observer queue is a demonstration aid, not a production queue and not the Consumer application's processing queue.

After placing an order or performing a lifecycle action through the UI, inspect RabbitMQ and logs:

```powershell
kubectl --context=minikube exec -n farmdirect deployment/rabbitmq -- rabbitmqctl list_queues name messages consumers
kubectl --context=minikube exec -n farmdirect deployment/rabbitmq -- rabbitmqctl list_bindings source_name destination_name routing_key
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/consumer-service -n farmdirect --since=10m
```

These are read-only inspections. The queue should list `consumer.order-events` and its consumer count (normally 1); messages may be zero after the active listener consumes them. The DLQ should be present. Bindings should show all four routing keys to the main queue and `order.dead` from the DLX to the DLQ. Order logs should contain `Published outbox event ... routingKey=...`; Consumer logs should contain `Consumed order event id=... routingKey=...` (or `Ignoring duplicate order event ...` for a duplicate). If the CLI is slow, wait; do not purge queues. If a queue/binding is absent, check RabbitMQ and service logs.

Source: [Order RabbitConfig](../order-service/src/main/java/com/farmdirect/order/config/RabbitConfig.java), [OutboxPublisher](../order-service/src/main/java/com/farmdirect/order/messaging/OutboxPublisher.java), and [Consumer OrderEventListener](../consumer-service/src/main/java/com/farmdirect/consumer/messaging/OrderEventListener.java). The Kubernetes broker manifest does not mount a PVC, so RabbitMQ queue persistence does not survive broker storage loss; the outbox remains in MySQL until successfully published.

**Key explanation:** “The outbox avoids the database/broker dual-write gap during order state changes. The publisher waits for broker confirmation and retries unmarked events; delivery is at-least-once, so the Consumer listener deduplicates by event ID in its own database. The direct exchange routes lifecycle event keys into one Consumer queue, and a dead-letter route is configured.”

## 5. Resilience and fault tolerance

The repository records a previous live controlled test: with Product Service at zero replicas, Farmer and Consumer independent requests returned HTTP 200 and an order request requiring Product returned HTTP 503. Product was restored to its original replica count of one; catalogue access recovered and order/product data remained consistent. This outage test is intentionally **not** run during ordinary startup or read-only checks.

### 5.1 Before the demonstration

Confirm the system is healthy and record the exact replica count:

```powershell
kubectl --context=minikube get deployments,pods -n farmdirect
$originalReplicas = [int](kubectl --context=minikube get deployment product-service -n farmdirect -o jsonpath='{.spec.replicas}')
$originalReplicas
```

These commands are read-only. Expected Product Service is `1/1` and `$originalReplicas` is `1`. Do not proceed if any deployment is unhealthy or the replica value is empty/zero.

### Postman requests for the resilience demonstration

Use Postman against the API Gateway, not the frontend URL. In a separate PowerShell terminal, start and leave this port-forward running:

```powershell
kubectl --context=minikube -n farmdirect port-forward service/api-gateway 30080:8080
```

Set the Postman request base URL to `http://127.0.0.1:30080`. This address works only while the port-forward command is running. The currently configured Vite proxy target (`127.0.0.1:38081`) is for the local browser frontend; it is not the Postman URL unless you separately start a Gateway port-forward on that port. `localhost:30080` is also valid while the same port-forward is active. Do not use the frontend URL or a NodePort URL for these requests.

Create these requests. For the Consumer request, first log in as ADMIN and set the returned access token in Postman's **Authorization → Bearer Token**. Enter credentials in Postman's request body locally; never save or share them in an exported collection or screenshot.

| Purpose | Method | Postman URL | Authorization | Expected while Product is down |
|---|---|---|---|---|
| Gateway health | GET | `http://127.0.0.1:30080/actuator/health` | None | 200, `status: UP` |
| Farmer Service | GET | `http://127.0.0.1:30080/farmers` | None | 200 |
| Consumer Service | GET | `http://127.0.0.1:30080/consumers` | ADMIN Bearer token | 200 |
| Product catalogue | GET | `http://127.0.0.1:30080/products` | None | 5xx while Product Service has no ready instance; 200 after restoration |

For the login request, use `POST http://127.0.0.1:30080/auth/login`, choose **Body → raw → JSON**, and enter your own credentials:

```json
{
  "email": "<your-admin-email>",
  "password": "<enter-your-admin-password-in-Postman>"
}
```

Login should return 200. Use its `accessToken` only in Postman's Bearer Token field for the Consumer request. Keep the token and login response private. No request in this Postman list changes application records.

Before scaling Product Service, send the health and API requests once to confirm the normal baseline. During the planned outage, repeat `GET /farmers`, the authorized `GET /consumers`, and `GET /products`. The first two should remain 200; the catalogue should fail with a Gateway 5xx. After the PowerShell `finally` block restores Product Service, `GET /products` should return 200 again. Do not use `POST /orders` for this Postman demo.

### 5.2 Controlled Product Service outage and guaranteed restoration

**AVAILABILITY-CHANGING COMMAND:** scaling to zero stops Product Service and temporarily removes product-dependent functions. Run only for the planned demo against this local evaluation cluster.

Use this PowerShell `try/finally` pattern so restoration runs even when a request fails. Keep a separate terminal available for it; do not close the PowerShell session before `finally` completes.

```powershell
$originalReplicas = [int](kubectl --context=minikube get deployment product-service -n farmdirect -o jsonpath='{.spec.replicas}')
if ($originalReplicas -lt 1) { throw 'Product Service is not healthy at the expected replica count; stop the demo.' }
try {
    kubectl --context=minikube get pods -n farmdirect -l app=product-service
    kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=0
    kubectl --context=minikube wait --for=delete pod -l app=product-service -n farmdirect --timeout=180s

    # Use an ADMIN JWT stored only in memory, or show the equivalent UI requests.
    # Independent Farmer and Consumer requests should return HTTP 200.
    # POST /orders with a valid consumer/product body should fail safely with HTTP 503.

} finally {
    kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=$originalReplicas
    kubectl --context=minikube rollout status deployment/product-service -n farmdirect --timeout=360s
}
```

The scale command changes availability; the wait confirms the Product Pod has terminated. To make the documented HTTP checks, use the Gateway tunnel and valid authorized test identities. Farmer/Consumer GETs that are independent of Product should return 200; a dependent order operation should return controlled 503 and must not create an order. Avoid putting passwords or bearer tokens in shell history or screen output. If PowerShell is interrupted before `finally`, immediately run the restore commands below.

The restore command sets exactly the captured original replica count; rollout status waits for readiness. Then verify the whole cluster and data:

```powershell
kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=$originalReplicas
kubectl --context=minikube rollout status deployment/product-service -n farmdirect --timeout=360s
kubectl --context=minikube get deployments,pods,pvc -n farmdirect
Invoke-RestMethod "$gateway/products"
```

This changes availability only for the scale/restore; the remaining commands inspect status or perform a public GET. Expected: Product Service returns to `1/1`, all 12 Deployments are ready, PVCs remain Bound, and catalogue responds. The documented final check retained the existing order count and product stock after the outage. If recovery times out, repeat the scale to the captured count, inspect `describe pod` and logs, and do not continue with more experiments until it is Ready.

### 5.3 Implemented resilience behavior and limits

Order and Product services enable Feign circuit breakers. [ResilienceConfig](../order-service/src/main/java/com/farmdirect/order/config/ResilienceConfig.java) configures a 10-call sliding window, minimum five calls, a 50% failure threshold, a 10-second open interval, and a 6-second time limiter; HTTP 4xx responses are not counted as service outages, while transport failures and 5xx are. Feign connect/read timeouts are 2s/4s. Client fallback factories return controlled dependency-unavailable errors. Do not claim a retry policy for these synchronous calls: the verified configuration does not establish a general Feign retry policy. Recovery was verified after an actual unavailable dependency; a separate slow-response time-limiter measurement was not recorded.

**Key explanation:** “A Product Service outage does not stop the independent Farmer and Consumer services. An order that needs Product fails with 503 through the fallback instead of leaving the system crashed. When Product recovers, the Gateway catalogue works again. The order workflow compensates stock reservations if a later step fails; this is not a distributed transaction.”

## 6. Authentication at the API Gateway

### 6.1 Public and protected routes

Set `$gateway` to the current Gateway tunnel URL, then check a public endpoint and a protected endpoint without a token:

```powershell
$gateway = '<paste-the-current-gateway-tunnel-url-here>'
Invoke-WebRequest "$gateway/products" -SkipHttpErrorCheck | Select-Object -ExpandProperty StatusCode
Invoke-WebRequest "$gateway/orders/admin" -SkipHttpErrorCheck | Select-Object -ExpandProperty StatusCode
```

These GETs do not change data. Expected: public product browse returns `200`; protected admin orders without JWT returns `401`. If PowerShell version lacks `-SkipHttpErrorCheck`, use `try { Invoke-WebRequest ... } catch { [int]$_.Exception.Response.StatusCode }` and print only the status code.

### 6.2 Login, authorized ADMIN, and insufficient role

Use the frontend login page for the cleanest demo: sign in with the existing ADMIN credentials held privately, then show the admin dashboard. Do not display credentials or the JWT. The Gateway login endpoint is `POST /auth/login`; it issues an HS256 JWT. The Gateway checks its signature and expiry, then maps the `role` claim to role authority. Demonstrate authorized ADMIN and route-role enforcement through the UI or authenticated HTTP client without printing the token:

- `GET /orders/admin` with ADMIN JWT: expected `200`.
- `GET /orders/farmer/<farmerId>` with ADMIN JWT: expected `403`, because this specific route is restricted to FARMER by Gateway configuration.
- `PUT /farmers/<farmerId>/verify` with ADMIN JWT: expected successful verification response (normally `200`) if a pending demo farmer exists; it changes business data, so perform only as the intentional admin demo action.

For a curl/PowerShell API client, keep the token in a private in-memory variable and never echo it, paste it into documentation, or capture it in a recording. Use the login response in the client UI's protected token field; do not write an example that prints the response body. The stored ADMIN credential is in private configuration and is never changed by this guide.

`IdentityHeaderFilter` removes client-supplied `X-FarmDirect-User`, `X-FarmDirect-Role`, `X-FarmDirect-Profile-Id`, and `X-FarmDirect-Internal-Key`; it then inserts identity derived from the validated JWT and the internal service key. Downstream business services also validate ownership/profile claims and the internal key. Public ADMIN registration is disabled.

Relevant code: [Gateway SecurityConfig](../api-gateway/src/main/java/com/farmdirect/gateway/SecurityConfig.java), [identity header filter](../api-gateway/src/main/java/com/farmdirect/gateway/IdentityHeaderFilter.java), and [Auth token service](../auth-service/src/main/java/com/farmdirect/auth/service/TokenService.java).

**Key explanation:** “The Gateway is the public API boundary. Public product browsing works without a token, but `/orders/admin` returns 401 when unauthenticated. The Gateway validates JWT signature and expiry, enforces roles, strips spoofable identity headers, and forwards identity from verified claims. A valid ADMIN request succeeds on its ADMIN route; an ADMIN cannot use the FARMER-only order route and receives 403.”

## 8. Troubleshooting (non-destructive first)

### Docker Desktop or Minikube is unavailable

```powershell
docker info
minikube status -p minikube
minikube start -p minikube --driver=docker --cpus=4 --memory=6144 --disk-size=30g
```

First checks Docker Engine/profile status; last command starts the existing profile if stopped and changes runtime availability. Wait for Docker Desktop Engine. If start fails, retain the profile and inspect the reported error; do not run `minikube delete`.

### Pods are Pending or CrashLoopBackOff

```powershell
kubectl --context=minikube get pods -n farmdirect -o wide
kubectl --context=minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp
$podName = Read-Host 'Enter the affected Pod name from kubectl get pods'
kubectl --context=minikube describe pod $podName -n farmdirect
kubectl --context=minikube logs pod/$podName -n farmdirect --previous
```

These are read-only diagnostics. Check scheduling/resource events, readiness, and the prior container log. Do not delete the PVC or database Pod to “reset” it.

### Database pod unavailable

```powershell
kubectl --context=minikube get pods,pvc -n farmdirect
$databasePodName = Read-Host 'Enter the database Pod name from kubectl get pods'
kubectl --context=minikube describe pod $databasePodName -n farmdirect
kubectl --context=minikube logs deployment/postgres -n farmdirect --since=10m
kubectl --context=minikube logs deployment/mongodb -n farmdirect --since=10m
kubectl --context=minikube logs deployment/mysql -n farmdirect --since=10m
```

These inspect readiness and logs only. Confirm the database's PVC is Bound and check the relevant readiness events. Never delete or recreate a PVC/database to recover a demo.

### Frontend or Gateway tunnel fails

```powershell
kubectl --context=minikube get services,endpoints frontend api-gateway -n farmdirect
kubectl --context=minikube get pods -n farmdirect -l 'app in (frontend,api-gateway)'
```

These are read-only. If Pods and endpoints are ready, stop only the failed tunnel with Ctrl+C and open a new tunnel terminal for the affected Service using either `minikube service frontend -n farmdirect --url` or `minikube service api-gateway -n farmdirect --url`. Use the URL printed by that command. Alternative fixed port-forwards are in §1.3.

### Gateway returns 401, 403, or 503

- `401`: expected for missing/invalid/expired JWT on protected routes; sign in again through the frontend. Do not paste the JWT in chat or terminal output.
- `403`: authenticated role or profile ownership is insufficient; use the correct role/account and own profile.
- `503`: a required downstream dependency may be unavailable or its circuit breaker/fallback is active. Check Deployment readiness and recent logs:

```powershell
kubectl --context=minikube get deployments,pods -n farmdirect
kubectl --context=minikube logs deployment/api-gateway -n farmdirect --since=10m
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m
```

These commands only inspect. Do not bypass Gateway security or add identity headers manually.

### RabbitMQ unavailable or events not visible

```powershell
kubectl --context=minikube get pod,service,endpoints rabbitmq -n farmdirect
kubectl --context=minikube logs deployment/rabbitmq -n farmdirect --since=10m
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/consumer-service -n farmdirect --since=10m
```

These are read-only. Check broker readiness, publisher confirms/failures, listener errors, and queue consumers. Messages may be consumed quickly, so an empty queue with one consumer is normal; use published/consumed logs and the outbox/database evidence. Do not purge queues.

### Product Service does not recover

```powershell
kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=$originalReplicas
kubectl --context=minikube rollout status deployment/product-service -n farmdirect --timeout=360s
kubectl --context=minikube describe deployment product-service -n farmdirect
kubectl --context=minikube get pods -n farmdirect -l app=product-service
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m
```

The first command intentionally changes availability and restores the captured count. The rest wait or inspect. Confirm the value of `$originalReplicas` is the captured original value, normally one; do not blindly scale to zero or alter other resources. If rollout still fails, stop the demonstration and diagnose the displayed readiness/log error. Do not continue testing while Product is unavailable.

## 9. Project shutdown and restart

First stop each local service tunnel by pressing `Ctrl+C` in its own terminal. To stop the Minikube VM while keeping its profile and database PVCs:

```powershell
minikube stop -p minikube
```

This stops runtime availability but retains the profile and persistent cluster data. It does not delete records. To resume later, start the same profile and recheck health:

```powershell
minikube start -p minikube --driver=docker --cpus=4 --memory=6144 --disk-size=30g
kubectl --context=minikube get deployments,pods,services,pvc -n farmdirect
```

Starting a stopped profile may change runtime availability; the `get` command is read-only. Wait for all Deployments to become ready and recreate the frontend/Gateway tunnels as in §1.3. The PVCs and database records should remain. **Never run `minikube delete`, delete the `farmdirect` namespace/PVCs/PVs, the legacy cleanup script, `docker compose down -v`, or `docker system prune` as shutdown steps.** Those operations may irreversibly remove data or unrelated images.

## 10. Live deployment verification snapshot

This section records the final read-only audit. **LIVE VERIFIED** means the command/request was executed against the current Minikube deployment during this audit. **SOURCE VERIFIED** means confirmed from checked-in source only. **PREVIOUSLY REPORTED** refers to evidence recorded in the project status/evaluation docs, not rerun here. **NOT VERIFIED** means this audit did not establish the behavior.

### Deployment and databases

- `kubectl --context=minikube config current-context` returned `minikube`; Minikube host, kubelet, and API server were Running.
- All 12 Deployments were `1/1` ready; all 12 Pods were `Running` and Ready; every Service had endpoints. `postgres-data`, `mongo-data`, and `mysql-data` were `Bound` at 2Gi.
- Eureka returned six applications, each with one `UP` instance: API Gateway, Auth, Farmer, Consumer, Product, and Order.
- Through temporary Gateway and Frontend port-forwards, Gateway Actuator reported `UP`, `GET /products` returned HTTP 200, and Frontend `/` returned HTTP 200. All temporary forwards were stopped after checks.
- PostgreSQL listed `auth_db`, `farmer_db`, and `consumer_db`. Current read-only counts: 4 Farmer profiles, 6 Consumer profiles, and one FARMER Auth account linked to an existing Farmer profile. MongoDB `product_db` contained 10 products; MySQL `order_db` contained 1 order.
- The previously recorded product ID `6b10fca9b591dd55279538c8` was not present in the current MongoDB query. Its earlier reported 2.5kg stock value is therefore **not current verified evidence**. No product or stock was changed during this audit.

### Synchronous communication

- **LIVE VERIFIED 2026-12-03:** ADMIN `GET /products/farmers/1/eligibility` through the Gateway returned HTTP 200 and `{"farmerId":1,"eligible":true}`; the same request without a token returned HTTP 401.
- Product Service's `Starting`/`Completed farmer eligibility Feign check` and Farmer Service's `Received farmer eligibility diagnostic request` logs recorded the same generated diagnostic ID. This confirms the running Product image made the synchronous OpenFeign request to the running Farmer image.
- **READ-ONLY:** the endpoint only fetches Farmer data and computes eligibility. Product count remained 10, the projected product ID/quantity/status hash matched its pre-rollout value, and the existing order snapshot remained unchanged.
- Ordinary Product catalogue GETs still do not invoke FarmerClient. Use this explicit ADMIN diagnostic GET to demonstrate the call; product POST is not needed.

### Asynchronous communication

- RabbitMQ reported durable direct exchange `farmdirect.orders` and `farmdirect.orders.dlx`.
- `consumer.order-events` had 0 pending messages and 1 active consumer; `consumer.order-events.dlq` had 0 pending messages and no consumer.
- Live bindings routed `order.placed`, `order.cancelled`, `order.delivered`, and `farmer.rated` from `farmdirect.orders` to `consumer.order-events`; `order.dead` routed from the DLX to the DLQ.
- MySQL had 3 published outbox rows (one each for `order.placed`, `order.delivered`, and `farmer.rated`). Consumer PostgreSQL had 3 processed event IDs; comparing IDs in memory, all 3 published IDs matched processed IDs. Identifiers were not printed.
- No matching publisher/consumer event lines appeared in the current 24-hour application log query. The live outbox/consumer ID match demonstrates publication and processing evidence from persisted state; earlier docs separately report matching publication/consumption logs. No order or message was created/purged in this audit.

### Gateway security verification

Requests went through the Kubernetes `api-gateway` Service using temporary local port-forwards; no direct Order Service URL was used. Status-only results:

| Request | Observed status |
|---|---:|
| Public `GET /products` without token | 200 |
| `GET /orders/admin` without token | 401 |
| ADMIN `GET /orders/admin` | 200 |
| ADMIN `GET /orders/farmer/1` | 403 |

The authenticated requests used the configured ADMIN credentials privately; no credentials or JWT were printed. The last result matches the Gateway's FARMER-only matcher. Farmer-own versus other-farmer live requests were not run because no Farmer login credential was available. Gateway application logs did not emit request-level matcher decisions.

### Resilience and image identity

- **LIVE VERIFIED now:** Product Service is healthy at `1/1`; the final read-only check found all 12 Deployments ready and all three PVCs Bound. No outage was induced in this audit.
- **PREVIOUSLY REPORTED:** `TEST-RESULTS.md` record the controlled Product Service outage: independent Farmer/Consumer calls returned 200, dependent order returned 503, then Product was restored to one replica and order/stock consistency was checked.
- **LIVE IMAGE METADATA:** after replacing stale cached tags with explicit Docker image archives, the Gateway, Product, and Farmer Pod image IDs matched the new builds (`77b9169b…`, `996d8ba6…`, and `a3f85a5a…`, respectively). The three services completed rollout and were Ready. A normal direct `minikube image load <same-tag>` left stale IDs in this profile; `scripts/deploy-minikube.ps1` now exports each image to a unique temporary archive and loads it with `--overwrite=true`, then removes only that temporary archive. Other service images were not changed.

## Final read-only health check

```powershell
kubectl --context=minikube get nodes
kubectl --context=minikube get deployments,pods,services,endpoints,pvc -n farmdirect
Invoke-RestMethod "$gateway/actuator/health"
Invoke-RestMethod "$gateway/products"
```

Expected: Minikube node `Ready`; all 12 Deployments ready (normally `1/1`); Pods Running/Ready; Services have endpoints; three DB PVCs Bound; Gateway reports `UP`; product browse returns HTTP 200. If the outage demo was run, verify Product is restored to its original count before finishing.
