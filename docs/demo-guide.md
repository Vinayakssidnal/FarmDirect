# FarmDirect practical demonstration guide

This guide covers a safe, repeatable demonstration of FarmDirect using
the existing Minikube profile (`minikube`) and namespace (`farmdirect`).
Commands use PowerShell 7. Kubernetes commands explicitly select
`--context=minikube`.

The guide is intended for a developer demonstration. Use existing test
accounts and test data. Do not expose credentials, JWTs, Kubernetes
Secrets, password hashes, or private customer data in terminal output,
screenshots, recordings, or shared collections.

## 1. Demonstration preparation

### 1.1 Prerequisites

-   Docker Desktop with its Linux container engine running.
-   Minikube and `kubectl`.
-   PowerShell 7.
-   Node.js and npm if running the frontend locally.
-   Access to approved demo credentials for ADMIN, FARMER, and CONSUMER
    accounts.
-   A test product with sufficient available stock if demonstrating
    checkout.

The existing Minikube profile is expected to use the Docker driver, 4
CPUs, 6144 MB memory, and 30 GB configured disk. Do not delete or
recreate the profile, namespace, PVCs, or database resources as part of
a normal demonstration.

### 1.2 Check the existing cluster

``` powershell
docker info
minikube status -p minikube
kubectl --context=minikube get nodes
kubectl --context=minikube get deployments,pods,services,pvc -n farmdirect
```

These commands inspect the current environment. Continue only when the
Minikube node is `Ready`, workloads are healthy, and the three database
PVCs are `Bound`. The expected application workload is eight Deployments
(seven Java services, including Eureka, plus the frontend); the
remaining four Deployments run PostgreSQL, MongoDB, MySQL, and RabbitMQ.
In total, the namespace is expected to contain 12 Deployments.

If a workload is not ready, use the non-destructive troubleshooting
section before proceeding.

### 1.3 Start local access to the frontend and Gateway

Use separate PowerShell windows and leave each port-forward running for
as long as its URL is needed.

**Terminal 1 --- Gateway:**

``` powershell
kubectl --context=minikube -n farmdirect port-forward service/api-gateway 38080:8080
```

The Gateway is available at `http://127.0.0.1:38080` while this command
is running.

**Terminal 2 --- Frontend:**

``` powershell
kubectl --context=minikube -n farmdirect port-forward service/frontend 30081:80
```

Open `http://127.0.0.1:30081` in the browser. If the frontend Service
uses a different name in the checked-out manifests, use the actual
Service name shown by `kubectl get services -n farmdirect`.

For a local Vite development frontend instead, use a separate terminal:

``` powershell
cd frontend
npm install
npm run dev
```

The Vite development server is expected to use the repository's
configured Gateway proxy target. Confirm the proxy target in
`frontend/vite.config.*` before using it. Do not assume the Vite URL is
the Gateway URL for Postman or direct API checks.

### 1.4 Basic Gateway checks

In a PowerShell window:

``` powershell
$gateway = 'http://127.0.0.1:38080'
Invoke-RestMethod "$gateway/actuator/health"
Invoke-RestMethod "$gateway/products"
```

The health endpoint should report `status: UP`; the product endpoint
should return a JSON product collection. These are read-only GET
requests.

### 1.5 Browser demonstration sequence

1.  **Marketplace:** Open `/` and wait for the live catalogue. Search by
    product or farmer name, choose a category, and open a product
    detail. The list is loaded through `GET /products` via the Gateway;
    no mock catalogue is used. Add to basket only for an approved
    checkout demonstration. Checkout creates a real order and reserves
    stock, so use an approved demo consumer and a product with
    sufficient available stock.
2.  **Login and role landing:** Open **Sign in**. Enter existing account
    credentials directly into the form; obtain the ADMIN password
    privately from the approved credential source. Never print or paste
    `.env`, a password, or a JWT. A successful login displays **Login
    successful**. Users land at **Dashboard** by default; an explicit
    protected-route `next` destination may override this. ADMIN can open
    **System Demonstration** from the role navigation.
3.  **ADMIN system demonstration:** From **System Demonstration**,
    select **Refresh checks**. The page makes read-only Gateway requests
    for health and the Farmer, Consumer, Product, and ADMIN Order APIs.
    An ADMIN response from `GET /orders/admin` shows loaded order data
    and confirms authorized access. Select **Test unauthenticated
    request** to send `GET /orders/admin` without the session token;
    expect the actual HTTP 401 alert while the ADMIN session remains
    intact.
4.  **OpenFeign demonstration:** On the same ADMIN page, select **Check
    farmer** for a listed farmer. This read-only action calls Product
    Service's `GET /products/farmers/{farmerId}/eligibility`; Product
    Service invokes Farmer Service through `FarmerClient`. The page
    shows the real result. If requested, use Product and Farmer Service
    logs to show their matching diagnostic ID; the browser does not
    fabricate or display a correlation ID.
5.  **FARMER authorization and account:** Sign out, sign in with an
    existing FARMER account, then open **My account**. Review the
    profile and verification state. Select **Test ADMIN-only access**;
    the read-only `GET /orders/admin` request should return HTTP 403,
    show the access-denied alert, and leave the FARMER signed in. Use
    the existing farmer dashboard for listings and orders.
6.  **CONSUMER account and orders:** Sign out, sign in with an existing
    CONSUMER account, then open **My account** to review the consumer
    profile and address. Browse the Marketplace, and use **My orders**
    for the existing order view. Keep My Orders behavior unchanged. Any
    checkout creates live order data and changes product stock; only
    perform it as an approved demonstration using an appropriate demo
    account and product.
7.  **Administrator management:** Use **Dashboard** for existing admin
    management features. **My account** is a separate informational
    account page for ADMIN; the admin dashboard and System Demonstration
    remain separate destinations.
8.  **Finish:** Sign out, stop Vite with Ctrl+C in its terminal if it
    was started, and stop only the Gateway/frontend port-forwards with
    Ctrl+C in their respective terminals when the demo is finished. No
    namespace, Deployment, PVC, or database cleanup is needed.

### 1.6 Interpreting status results

The System Demonstration page labels **Eureka**, **Auth Service
health**, **RabbitMQ**, and **Database/PVC persistence** as `UNKNOWN`
when the current Gateway does not expose safe read-only status endpoints
for those checks. Do not present `UNKNOWN` as `UP`; use the deployment,
database, and event checks in this guide for terminal evidence.

Do not treat historical test results or an earlier deployment snapshot
as proof of the current live state. During a demonstration, report the
status actually returned by the current environment.

## 2. Minikube deployment

### 2.1 Show Minikube, Deployment, Pod, Service, and PVC state

``` powershell
minikube status -p minikube
kubectl --context=minikube get nodes
kubectl --context=minikube get deployments -n farmdirect -o custom-columns=NAME:.metadata.name,READY:.status.readyReplicas,DESIRED:.spec.replicas
kubectl --context=minikube get pods -n farmdirect -o wide
kubectl --context=minikube get services,endpoints -n farmdirect
kubectl --context=minikube get pvc -n farmdirect
```

These commands inspect status. Expected: Minikube and its node are
running/Ready; 12 Deployments are `1` ready of `1` desired; Pods are
`Running`/Ready; Services have endpoints; the three database claims are
`Bound`. If an endpoint is empty, check its matching Pods and labels
with `describe service` and `get pods --show-labels`.

Explain the Kubernetes objects: a **Deployment** declares the desired
number and version of Pods; a **Pod** runs a service container; a
**Service** gives matching Pods a stable cluster DNS name and port; a
**PVC** requests persistent storage mounted by a database Pod;
**Minikube** provides the local Kubernetes cluster used for this
demonstration.

### 2.2 Show frontend, Gateway, and Eureka

``` powershell
$gateway = 'http://127.0.0.1:38080'
Invoke-RestMethod "$gateway/actuator/health"
Invoke-RestMethod "$gateway/products"
```

Use the Gateway port-forward URL for `$gateway`, never the Frontend URL.
Eureka is a ClusterIP Service and is not exposed on `localhost:8761` by
default. In a separate terminal, run:

``` powershell
kubectl --context=minikube -n farmdirect port-forward service/eureka-server 18761:8761
```

Then query:

``` powershell
Invoke-RestMethod 'http://127.0.0.1:18761/eureka/apps' -Headers @{ Accept = 'application/json' }
```

Keep each port-forward running while using its URL. These are read-only
HTTP GETs. A connection failure usually means the tunnel is closed or
the service is not ready; check Service endpoints and recent Pod events.

Relevant implementation: [Kubernetes application
manifests](../k8s/apps.yaml), [database and PVC
manifests](../k8s/databases/storage.yaml), [RabbitMQ
manifest](../k8s/messaging/rabbitmq.yaml), and [Minikube deployment
guide](DEPLOYMENT.md). Use the actual manifest paths in the current
repository if they differ.

**Key explanation:** "Minikube runs the system in the `farmdirect`
namespace. Deployments keep the desired replicas running, Services
provide stable in-cluster addresses, and database PVCs preserve database
files when a Pod is replaced. The frontend and Gateway are the
externally exposed application entry points; business services are
internal."

## 3. Database-per-service

### 3.1 Explain ownership

  Service            Owned database   Technology   Kubernetes connection
  ------------------ ---------------- ------------ -----------------------
  Auth Service       `auth_db`        PostgreSQL   `postgres:5432`
  Farmer Service     `farmer_db`      PostgreSQL   `postgres:5432`
  Consumer Service   `consumer_db`    PostgreSQL   `postgres:5432`
  Product Service    `product_db`     MongoDB      `mongodb:27017`
  Order Service      `order_db`       MySQL        `mysql:3306`

Each service owns its schema, repositories, and data. Kubernetes runs
one PostgreSQL server for three separate logical databases; sharing the
server does not mean sharing tables or database ownership. Services
communicate through APIs/events, not by reading another service's
database. PostgreSQL credentials are configured through environment
variables/Secrets; never print their values.

Configuration is visible in each service's `application.yml` and the
Kubernetes ConfigMap. PostgreSQL's `POSTGRES_DB` may be `farmer_db`; the
initialization configuration creates `consumer_db` and `auth_db`.
Confirm actual names and manifest paths in the checked-out configuration
before presenting them.

### 3.2 Safe read-only database evidence

The following examples run read-only queries inside existing database
Pods. Adjust Deployment names only if
`kubectl get deployments -n farmdirect` shows different names. Do not
print credentials or Secret values.

``` powershell
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d postgres -c "SELECT datname FROM pg_database WHERE datistemplate = false ORDER BY datname;"
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d farmer_db -c 'SELECT count(*) AS farmers FROM farmers;'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c 'SELECT count(*) AS consumers FROM consumers;'
kubectl --context=minikube exec -n farmdirect deployment/mongodb -- mongosh --quiet product_db --eval 'db.products.countDocuments({})'
kubectl --context=minikube exec -n farmdirect deployment/mysql -- sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -e "SELECT COUNT(*) FROM order_db.orders;"'
```

Run these only after confirming the actual Deployment names and
database/table names from the manifests and service configuration. A
database client may prompt for a password depending on the container
setup; do not put secrets into command history.

### 3.3 Show service-owned tables and collections

Run read-only commands separately. PostgreSQL has three service-owned
databases; MongoDB uses a collection rather than SQL tables.

``` powershell
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d auth_db -c '\dt'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d farmer_db -c '\dt'
kubectl --context=minikube exec -n farmdirect deployment/postgres -- psql -U postgres -d consumer_db -c '\dt'
kubectl --context=minikube exec -n farmdirect deployment/mysql -- sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "SHOW TABLES FROM order_db;"'
kubectl --context=minikube exec -n farmdirect deployment/mongodb -- mongosh --quiet product_db --eval 'show collections'
```

Expected table names depend on the current schema. Typical examples
include `auth_users`, `farmers`, `consumers`, `processed_order_events`,
`orders`, `order_items`, and `order_outbox`; verify against the actual
migrations/entities rather than assuming every table exists.

Avoid `SELECT *` on authentication tables because they may contain
password hashes. If displaying sample rows, select only non-secret
columns and keep real customer information private.

## 4. Service communication

### 4.1 Synchronous communication through OpenFeign

The service-to-service calls to explain should be verified against the
current source code before presenting exact method names or routes. The
architecture includes synchronous calls such as:

  ------------------------------------------------------------------------
  Caller                  Purpose                 Example business
                                                  operation
  ----------------------- ----------------------- ------------------------
  Auth Service → Farmer   Validate farmer profile Farmer profile linking
  Service                 ownership               

  Auth Service → Consumer Validate consumer       Consumer profile linking
  Service                 profile ownership       

  Product Service →       Validate farmer before  Product creation and
  Farmer Service          product operations      eligibility check

  Order Service →         Validate                Order placement
  Consumer Service        consumer/address        

  Order Service → Product Reserve or release      Order
  Service                 product stock           placement/cancellation
                                                  compensation

  Order Service → Farmer  Update farmer rating    Order rating
  Service                 after delivery          
  ------------------------------------------------------------------------

OpenFeign clients use service discovery to resolve service names through
Eureka. Timeout and circuit-breaker settings are defined in the relevant
service configuration. Do not claim a retry policy unless it is
explicitly configured and verified.

**Read-only eligibility demonstration:** If the ADMIN System
Demonstration page exposes the farmer eligibility check, use that UI
action. It should call the Product Service eligibility endpoint, which
then invokes Farmer Service. Confirm the exact route in the current
Gateway and Product Service controllers. This is a read-only
demonstration and should not create a product or change stock.

To inspect recent logs without exposing tokens or secrets:

``` powershell
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/farmer-service -n farmdirect --since=10m
```

A matching diagnostic/correlation ID in both services is useful evidence
only if the current implementation logs that ID. Do not claim a Feign
call occurred based solely on Eureka registration or a successful
catalogue GET.

### 4.2 Asynchronous communication through RabbitMQ

Explain the event flow implemented by the current code: Order Service
persists order state and an outbox event, publishes the event to
RabbitMQ, and Consumer Service handles the event. The consumer should be
idempotent if it records processed event IDs. Verify exchange names,
queue names, routing keys, dead-letter configuration, and publisher
confirmation behavior in the current RabbitMQ configuration and listener
code before presenting exact values.

To inspect queues and bindings:

``` powershell
kubectl --context=minikube exec -n farmdirect deployment/rabbitmq -- rabbitmqctl list_queues name messages consumers
kubectl --context=minikube exec -n farmdirect deployment/rabbitmq -- rabbitmqctl list_bindings source_name destination_name routing_key
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/consumer-service -n farmdirect --since=10m
```

These are inspection commands. A queue may show zero ready messages
because the active consumer processes messages quickly. Use
publisher/consumer logs and the consumer's processed-event records as
supporting evidence. Do not purge queues during a demonstration.

If the RabbitMQ Management UI is enabled, expose it only through a
temporary local port-forward:

``` powershell
kubectl --context=minikube -n farmdirect port-forward service/rabbitmq 15672:15672
```

Open `http://127.0.0.1:15672` and sign in with credentials from private
local configuration. Never include credentials in screenshots,
recordings, or shared Postman collections. The exact Service name and
management-plugin availability must be checked in the current manifests.

A checkout used to generate a RabbitMQ event creates a real order and
reserves stock. Use only an approved test consumer and a test product
with sufficient stock. Do not create an order using a real customer's
account.

## 5. Resilience and fault tolerance

The project may demonstrate that independent services remain available
when Product Service is unavailable, while product-dependent operations
fail with a controlled error. Run an outage demonstration only on an
approved local evaluation cluster, never on a shared or production
environment.

### 5.1 Before the demonstration

Confirm health and capture the original replica count:

``` powershell
kubectl --context=minikube get deployments,pods -n farmdirect
$originalReplicas = [int](kubectl --context=minikube get deployment product-service -n farmdirect -o jsonpath='{.spec.replicas}')
$originalReplicas
```

Expected Product Service replicas are normally `1`. Do not proceed if
the Deployment is unhealthy or the replica value is empty/zero.

### 5.2 Controlled Product Service outage with restoration

**Availability-changing operation:** scaling Product Service to zero
temporarily removes product-dependent functionality. Run only for a
planned demonstration on the local evaluation cluster. Keep the
PowerShell session open so the `finally` block can restore the original
replica count.

``` powershell
$originalReplicas = [int](kubectl --context=minikube get deployment product-service -n farmdirect -o jsonpath='{.spec.replicas}')
if ($originalReplicas -lt 1) { throw 'Product Service is not healthy at the expected replica count; stop the demo.' }

try {
    kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=0
    kubectl --context=minikube wait --for=delete pod -l app=product-service -n farmdirect --timeout=180s

    # Perform only the approved HTTP checks through the Gateway.
    # Independent Farmer/Consumer requests should remain available.
    # A product-dependent order operation should fail safely with a controlled error.
}
finally {
    kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=$originalReplicas
    kubectl --context=minikube rollout status deployment/product-service -n farmdirect --timeout=360s
}
```

The selector in the `wait` command must match the labels on the Product
Service Pods. Check `kubectl get pods -n farmdirect --show-labels` first
and use the actual selector. If PowerShell is interrupted before
`finally` completes, immediately restore the captured replica count
manually:

``` powershell
kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=$originalReplicas
kubectl --context=minikube rollout status deployment/product-service -n farmdirect --timeout=360s
```

After restoration, verify the cluster:

``` powershell
kubectl --context=minikube get deployments,pods,pvc -n farmdirect
Invoke-RestMethod "$gateway/products"
```

Expected: Product Service returns to its original replica count, all
Deployments are ready, PVCs remain Bound, and the catalogue responds
again. Do not continue testing while Product Service is unavailable.

### 5.3 Explain the implemented resilience behavior accurately

Describe the configured circuit breakers, timeouts, and fallback
behavior using the actual configuration in the current source. Do not
claim retries, automatic recovery timing, or a particular HTTP status
unless verified by the current implementation and a repeatable test. A
fallback should produce a controlled dependency-unavailable response
rather than leaving the caller in an uncontrolled failure state.

**Key explanation:** "Independent services can remain available when
Product Service is down. An operation that requires Product Service can
fail with a controlled response through the fallback. Once Product
Service is restored, product-dependent functionality becomes available
again. Order compensation is a workflow pattern, not a distributed
database transaction."

## 6. Authentication at the API Gateway

### 6.1 Public and protected routes

Set `$gateway` to the current Gateway port-forward URL, then check
public and protected endpoints without a token:

``` powershell
$gateway = 'http://127.0.0.1:38080'
Invoke-WebRequest "$gateway/products" -SkipHttpErrorCheck | Select-Object -ExpandProperty StatusCode
Invoke-WebRequest "$gateway/orders/admin" -SkipHttpErrorCheck | Select-Object -ExpandProperty StatusCode
```

These GETs do not change data. Expected: public product browsing returns
`200`; protected admin orders without a JWT returns `401`. If the
PowerShell version does not support `-SkipHttpErrorCheck`, use a
`try/catch` and print only the status code.

### 6.2 Login and role authorization

Use the frontend login page for the clearest demonstration. Sign in with
approved existing credentials, then show the role-appropriate dashboard.
Do not display credentials or the JWT.

The Gateway should validate the JWT signature and expiry, then enforce
route-role authorization. Demonstrate the actual routes configured in
the Gateway:

-   `GET /orders/admin` without a token: expected `401`.
-   `GET /orders/admin` with an ADMIN token: expected `200`.
-   A route restricted to another role, when called with an
    authenticated but insufficient role: expected `403`.

Use the current Gateway route configuration to select a valid
FARMER-only or CONSUMER-only example. Do not assume a route is
role-restricted without checking the code.

Never print the login response, token, Authorization header, or private
configuration. Do not attempt to bypass Gateway security by supplying
identity headers manually. The Gateway should remove client-supplied
identity headers and forward identity derived from a validated token and
trusted internal configuration.

Relevant code: inspect the Gateway security configuration, identity
filter, and Auth token service in the current source tree.

**Key explanation:** "The Gateway is the public API boundary. Public
catalogue browsing is available without a token, while protected routes
require a valid JWT. The Gateway validates the token and enforces roles
before forwarding the request."

## 7. Troubleshooting (non-destructive first)

### Docker Desktop or Minikube is unavailable

``` powershell
docker info
minikube status -p minikube
minikube start -p minikube --driver=docker --cpus=4 --memory=6144 --disk-size=30g
```

The first command checks Docker Engine; the final command starts the
existing profile if it is stopped and may change runtime availability.
Wait for Docker Desktop Engine. If startup fails, retain the profile and
inspect the reported error. Do not run `minikube delete`.

### Pods are Pending or CrashLoopBackOff

``` powershell
kubectl --context=minikube get pods -n farmdirect -o wide
kubectl --context=minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp
$podName = Read-Host 'Enter the affected Pod name'
kubectl --context=minikube describe pod $podName -n farmdirect
kubectl --context=minikube logs pod/$podName -n farmdirect --previous
```

These are read-only diagnostics. Check scheduling/resource events,
readiness, and the previous container log. Do not delete a PVC or
database Pod to "reset" it.

### Database Pod unavailable

``` powershell
kubectl --context=minikube get pods,pvc -n farmdirect
$databasePodName = Read-Host 'Enter the database Pod name'
kubectl --context=minikube describe pod $databasePodName -n farmdirect
kubectl --context=minikube logs deployment/postgres -n farmdirect --since=10m
kubectl --context=minikube logs deployment/mongodb -n farmdirect --since=10m
kubectl --context=minikube logs deployment/mysql -n farmdirect --since=10m
```

These inspect readiness and logs. Confirm the database PVC is Bound and
check relevant readiness events. Never delete or recreate a PVC/database
as a recovery shortcut.

### Frontend or Gateway tunnel fails

``` powershell
kubectl --context=minikube get services,endpoints -n farmdirect
kubectl --context=minikube get pods -n farmdirect -o wide
```

These are read-only. If Pods and endpoints are ready, stop only the
failed local port-forward with Ctrl+C and start a new port-forward in a
separate terminal. Use the actual Service name shown by
`kubectl get services -n farmdirect`.

### Gateway returns 401, 403, or 503

-   `401`: expected for a missing, invalid, or expired JWT on a
    protected route; sign in again through the frontend.
-   `403`: the authenticated role or profile ownership is insufficient;
    use the correct role/account and its own profile.
-   `503`: a required downstream dependency may be unavailable or its
    circuit breaker/fallback may be active. Inspect Deployment readiness
    and recent logs:

``` powershell
kubectl --context=minikube get deployments,pods -n farmdirect
kubectl --context=minikube logs deployment/api-gateway -n farmdirect --since=10m
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m
```

These commands only inspect status and logs. Do not bypass Gateway
security or add identity headers manually.

### RabbitMQ unavailable or events not visible

``` powershell
kubectl --context=minikube get pods,services,endpoints -n farmdirect
kubectl --context=minikube logs deployment/rabbitmq -n farmdirect --since=10m
kubectl --context=minikube logs deployment/order-service -n farmdirect --since=10m
kubectl --context=minikube logs deployment/consumer-service -n farmdirect --since=10m
```

Check broker readiness, publisher confirms/failures, listener errors,
and queue consumers. Messages may be consumed quickly, so an empty queue
with an active consumer can be normal. Use publish/consume logs and
processed-event database evidence. Do not purge queues.

### Product Service does not recover

``` powershell
kubectl --context=minikube scale deployment/product-service -n farmdirect --replicas=$originalReplicas
kubectl --context=minikube rollout status deployment/product-service -n farmdirect --timeout=360s
kubectl --context=minikube describe deployment product-service -n farmdirect
kubectl --context=minikube get pods -n farmdirect -o wide
kubectl --context=minikube logs deployment/product-service -n farmdirect --since=10m
```

The first command changes availability and restores the captured replica
count; the remaining commands wait or inspect. Confirm
`$originalReplicas` is the captured original value, normally one. Do not
blindly scale to zero or alter other resources. If rollout still fails,
stop the demonstration and diagnose the readiness/log error.

## 8. Project shutdown and restart

First stop each local port-forward by pressing Ctrl+C in its own
terminal. Stop the Minikube VM while retaining its profile and database
PVCs:

``` powershell
minikube stop -p minikube
```

This stops runtime availability but retains the profile and cluster
data. It does not delete records. To resume later:

``` powershell
minikube start -p minikube --driver=docker --cpus=4 --memory=6144 --disk-size=30g
kubectl --context=minikube get deployments,pods,services,pvc -n farmdirect
```

Wait for all Deployments to become ready and recreate the
frontend/Gateway port-forwards as described in section 1.3. PVCs and
database records should remain.

**Never use these as shutdown steps:** `minikube delete`, deleting the
`farmdirect` namespace/PVCs/PVs, destructive cleanup scripts,
`docker compose down -v`, or `docker system prune`. These operations may
irreversibly remove data or unrelated images.

## 9. Final read-only health check

``` powershell
kubectl --context=minikube get nodes
kubectl --context=minikube get deployments,pods,services,endpoints,pvc -n farmdirect
Invoke-RestMethod "$gateway/actuator/health"
Invoke-RestMethod "$gateway/products"
```

Expected: Minikube node `Ready`; application and infrastructure
Deployments ready; Pods Running/Ready; Services have endpoints; three
database PVCs Bound; Gateway reports `UP`; product browsing returns HTTP
200. If the resilience demonstration was run, verify Product Service is
restored to its original replica count before finishing.

## 10. Demo safety checklist

-   Use only approved test accounts and test products.
-   Never expose passwords, JWTs, Secret values, password hashes, or
    customer data.
-   Treat checkout, product creation, ratings, verification, and order
    actions as real data changes.
-   Prefer read-only GET requests for architecture demonstrations.
-   Do not delete namespaces, Deployments, PVCs, PVs, or database
    resources during normal shutdown.
-   Restore any intentionally changed replica count before ending the
    demonstration.
-   Report only results observed in the current run; do not present old
    snapshots as current evidence.
