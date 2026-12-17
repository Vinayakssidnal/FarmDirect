# FarmDirect

FarmDirect is a farm-to-consumer marketplace built using Spring Boot microservices and a React frontend. Farmers publish verified produce, consumers browse and place orders, inventory is reserved safely, farmers process deliveries, and consumers can rate completed orders.

FarmDirect supports two deployment options:

- **Docker Compose:** Run the complete application locally on Windows, macOS, or Linux.
- **Minikube:** Deploy the application to Kubernetes using the Docker driver.

PowerShell 7 (`pwsh`) is used by the setup and deployment scripts. Docker Desktop can provide the Docker Engine required by Minikube; Docker Desktop Kubernetes is not used.

## Features

- Farmer and consumer registration, profile ownership checks, and role-based dashboards.
- Admin dashboard for managing farmers, consumers, products, and orders.
- Farmer verification before product listing.
- Searchable marketplace with category filtering, product details, cart, and checkout.
- Order history, cancellation, delivery workflow, and ratings/reviews.
- Separate database ownership for individual services.
- Eureka service discovery and synchronous OpenFeign communication.
- RabbitMQ lifecycle events using a transactional outbox.
- JWT authentication, BCrypt password hashing, gateway authorization, and internal service authentication.
- Idempotent order requests and stock reservations with compensating rollback.
- Resilience4j circuit breakers, time limiters, and client fallbacks.

## Architecture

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
    Order -- "Feign: rate farmer" --> Farmer

    Order --> Outbox[("MySQL transactional outbox")]
    Outbox --> Rabbit["RabbitMQ"]
    Rabbit --> Consumer
```

### Services and data ownership

| Service | Responsibility | Database |
|---|---|---|
| API Gateway | Public API routes, JWT validation, role checks, identity propagation | None |
| Auth Service | Registration, login, BCrypt, JWT creation, profile linking | PostgreSQL `auth_db` |
| Farmer Service | Farmer profiles, verification, ownership, ratings | PostgreSQL `farmer_db` |
| Consumer Service | Consumer profiles and lifecycle-event recording | PostgreSQL `consumer_db` |
| Product Service | Listings, expiry, stock reservation and release | MongoDB `product_db` |
| Order Service | Orders, idempotency, inventory compensation, transactional outbox | MySQL `order_db` |
| Eureka Server | Service registry | None |
| RabbitMQ | Event exchange, consumer queue and dead-letter queue | Broker queues |

Compose uses separate PostgreSQL instances for Auth, Farmer, and Consumer. Kubernetes uses one PostgreSQL server with three separate databases. Order and Product use MySQL and MongoDB respectively.

### Communication and reliability

The API Gateway discovers services through Eureka. Product Service communicates with Farmer Service to verify listing ownership. Order Service communicates with Consumer, Product, and Farmer Services through OpenFeign.

Order creation coordinates inventory without holding a database transaction across network calls. If a later item reservation fails, completed reservations are compensated. Reservation IDs support idempotent retries.

Order placement, cancellation, delivery, and farmer-rating changes store lifecycle events in the same MySQL transaction as the corresponding order change. A scheduled publisher sends events through RabbitMQ using publisher confirmations and mandatory routing. Failed sends remain pending for retry. Delivery is at-least-once, and consumers deduplicate events using `eventId`.

### Authentication and authorization

- Auth Service hashes passwords using BCrypt and issues one-hour HS256 JWTs.
- The API Gateway verifies token signatures and expiry.
- Role-based authorization is enforced at the Gateway.
- External identity headers are sanitized before forwarding requests.
- Protected business-service requests require `INTERNAL_SERVICE_KEY`.
- Public ADMIN registration is disabled.
- The initial administrator is created using `ADMIN_EMAIL` and `ADMIN_PASSWORD` when no administrator exists.

## Technology Stack

| Category | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 3.3.5, Spring Cloud 2023.0.3, Maven |
| Microservices | Eureka, OpenFeign, Resilience4j |
| Databases | PostgreSQL 16, MySQL 8.4, MongoDB 7 |
| Messaging | RabbitMQ 3.13 |
| Frontend | React 18, TypeScript, Vite 6 |
| Web Server | Nginx |
| Containerization | Docker, Docker Compose |
| Orchestration | Kubernetes, Minikube |

## Repository Structure

```text
api-gateway/          Gateway routes, JWT and security configuration
auth-service/         Authentication and profile linking
common/               Shared event types, exceptions and security
consumer-service/     Consumer profiles and RabbitMQ listener
eureka-server/        Eureka service registry
farmer-service/       Farmer profiles, verification and ratings
order-service/        Orders, transactional outbox and publisher
product-service/      Product listings and inventory management
frontend/             React and TypeScript application
k8s/                  Kubernetes manifests
scripts/              Deployment and utility scripts
docs/
  ARCHITECTURE.md                  System architecture and service interactions
  api-documentation.md             API endpoints and request/response details
  DEPLOYMENT.md                    Deployment and persistence guidance
  ENVIRONMENT.md                   Environment variables and secrets
  TROUBLESHOOTING.md               Common issues and solutions
  DEPLOYMENT-AND-STOP-START.md      Safe deployment and lifecycle operations
  demo-guide.md                    Application demonstration guide
  TEST-RESULTS.md                  Automated test results and limitations
Dockerfile             Backend image build
docker-compose.yml     Local Compose deployment
setup-env.ps1          Environment and Kubernetes Secret setup
start.ps1              Local image build and Minikube inspection
```

## Requirements

### Docker Compose

- Docker Engine
- Docker Compose plugin

### Minikube

- Docker Engine
- Minikube
- `kubectl`
- PowerShell 7

The Minikube deployment uses the Docker driver and loads application images directly into Minikube with `imagePullPolicy: Never`.

Java 21 and Maven 3.9+ are required for local backend development and tests. Node.js 22+ and npm are required for local frontend development and tests. These tools are supplied inside the Docker build process for containerized builds.

## Environment Configuration

Create a private `.env` file from `.env.example` if one does not already exist.

Use PowerShell 7 to generate the required local secrets:

```powershell
pwsh ./setup-env.ps1 -GenerateSecrets
```

For Minikube, configure the Kubernetes namespace, ConfigMap, and Secret:

```powershell
pwsh ./setup-env.ps1 -ConfigureKubernetes -KubernetesContext minikube
```

Configure your own credentials and secrets. Never commit or publish `.env`, real passwords, JWT signing keys, or internal service keys.

See [Environment Configuration](docs/ENVIRONMENT.md) for the full variable reference and security guidance.

## Running the Application

### Option 1: Docker Compose

From the repository root:

```powershell
pwsh ./setup-env.ps1 -GenerateSecrets
docker compose config --quiet
docker compose up --build
```

Open the application:

- Frontend: `http://localhost:3000`
- API Gateway: `http://localhost:8080`
- RabbitMQ Management: `http://localhost:15672`

To stop the application:

```powershell
docker compose down
```

Named database volumes are retained when using this command. Avoid adding `-v` unless you deliberately intend to delete the stored database data.

### Option 2: Minikube

From the repository root:

```powershell
pwsh ./setup-env.ps1 -GenerateSecrets
pwsh ./scripts/deploy-minikube.ps1
```

The deployment script uses the `minikube` profile with the Docker driver, builds and loads the application images, and deploys the Kubernetes resources.

After deployment, use the configured port-forwarding commands to access:

- Frontend: `http://localhost:30081`
- API Gateway: `http://localhost:30080`

See [Deployment Guide](docs/DEPLOYMENT.md) for deployment, access, verification, backup, and persistence instructions.

## Application Workflow

The main business workflow is:

1. Farmer registers an account.
2. Farmer creates a profile.
3. Admin verifies the farmer.
4. Verified farmer publishes products.
5. Consumer browses products and places an order.
6. Order Service reserves product stock.
7. Farmer processes the order.
8. Consumer receives the delivery.
9. Consumer rates the completed order.

The application includes separate dashboards for administrators, farmers, and consumers.

See the [Demo Guide](docs/demo-guide.md) for a complete walkthrough of the application.

## API Overview

The API Gateway is the entry point for frontend requests.

| Method and route | Purpose |
|---|---|
| `POST /auth/register` | Register a FARMER or CONSUMER account |
| `POST /auth/login` | Authenticate and obtain a JWT |
| `POST /auth/profile` | Link an account to an owned profile |
| `POST /farmers` | Create a farmer profile |
| `GET /farmers` | Browse farmer profiles |
| `PUT /farmers/{id}/verify` | Admin verifies a farmer |
| `POST /consumers` | Create a consumer profile |
| `GET /consumers/{id}` | Retrieve a consumer profile |
| `POST /products` | Create a product listing |
| `GET /products` | Browse products |
| `GET /products/{id}` | Retrieve product details |
| `POST /orders` | Place an order |
| `GET /orders/{id}` | Retrieve order details |
| `PUT /orders/{id}/cancel` | Cancel an eligible order |
| `PUT /orders/{id}/status` | Update order status |
| `PUT /orders/{id}/rate` | Rate a delivered order |

Order creation supports an `Idempotency-Key` header to make identical request retries safe.

## Verification and Tests

Backend tests:

```powershell
mvn -B test
```

Frontend tests and production build:

```powershell
Set-Location frontend
npm ci
npm test
npm run build
Set-Location ..
```

Validate the Compose configuration:

```powershell
docker compose config --quiet
```

For Minikube, inspect the cluster:

```powershell
kubectl --context minikube get nodes
kubectl --context minikube get pods -n farmdirect
kubectl --context minikube get deployments -n farmdirect
kubectl --context minikube get services -n farmdirect
kubectl --context minikube get pvc -n farmdirect
```

## Security and Data Persistence

- Keep `.env` and Kubernetes Secret values private.
- Use strong, unique credentials and signing keys.
- Do not expose internal service ports or databases to untrusted networks.
- Back up database data before maintenance.
- Deleting Kubernetes PVCs or the `farmdirect` namespace can permanently remove application data.
- Use the documented deployment and shutdown procedures rather than deleting storage resources.

## Documentation

- [Quickstart](QUICKSTART.md)
- [Architecture](docs/ARCHITECTURE.md)
- [API Documentation](docs/api-documentation.md)
- [Deployment Guide](docs/DEPLOYMENT.md)
- [Environment Configuration](docs/ENVIRONMENT.md)
- [Troubleshooting](docs/TROUBLESHOOTING.md)
- [Demo Guide](docs/demo-guide.md)
- [Deployment and Stop/Start](docs/DEPLOYMENT-AND-STOP-START.md)
- [Test Results](docs/TEST-RESULTS.md)
