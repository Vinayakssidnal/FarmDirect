# FarmDirect Minikube quickstart

Docker Compose is the simplest way to run FarmDirect locally on Windows, macOS, or Linux. For the official college Kubernetes evaluation, Minikube with the Docker driver is the supported Kubernetes target. Docker Desktop may provide Docker Engine on Windows/macOS; do not use Docker Desktop Kubernetes.

The Minikube profile uses:

- Profile: `minikube`
- Driver: `docker`
- CPUs: `4`
- Memory: `6144` MB
- Disk: `30` GB
- Kubernetes context: `minikube`

The repository owner must provide the clone URL. PowerShell 7 (`pwsh`), Docker Engine, and Docker Compose are needed for the commands below. Minikube and `kubectl` are additionally required for the Kubernetes deployment. The setup and deployment PowerShell scripts are written to run on Windows, macOS, and Linux.

## 1. Clone the repository

```powershell
git clone https://github.com/<OWNER>/<REPOSITORY>.git
Set-Location farmdirect
```

## Quick local run with Docker Compose

This option works on Windows, macOS, or Linux with Docker Engine and the Compose plugin. From the repository root, create `.env` and unique local secrets with PowerShell 7:

```powershell
pwsh ./setup-env.ps1 -GenerateSecrets
docker compose config --quiet
docker compose up --build
```

Open the frontend at `http://localhost:3000`. Stop with `Ctrl+C` or `docker compose down`; both keep the database volumes. Do not add `-v` unless you intend to erase the Compose databases. Use the Minikube steps below when you need the official Kubernetes evaluation deployment.

## 2. Check prerequisites

For Docker Compose, install Docker Engine and the Compose plugin. For Minikube, install Minikube and `kubectl`. Install PowerShell 7 on Windows, macOS, or Linux to run the shared scripts. Docker Desktop Kubernetes is not a deployment target. The image builds provide Java/Maven and Node/npm in containers; host installations are only needed for local development and tests.

```powershell
docker --version
docker info
minikube version
kubectl version --client
```

The Docker Engine must be running. The deployment script starts or resumes only the `minikube` profile and verifies the `minikube` Kubernetes node.

## 3. Configure credentials

Create `.env` if it does not exist, generate unique local secrets with PowerShell 7, and edit the non-secret admin email privately if desired:

```powershell
pwsh ./setup-env.ps1 -GenerateSecrets
```

The template includes `ADMIN_EMAIL` and `ADMIN_PASSWORD`, database credentials, RabbitMQ credentials, `JWT_SECRET`, and `INTERNAL_SERVICE_KEY`. The setup script generates placeholder passwords/keys and preserves existing configured values. It prints variable names and status only, never secret values. `.env` is ignored by Git; do not commit or share it.

Set `ADMIN_EMAIL` to the address you want to use. `ADMIN_PASSWORD` is generated into `.env`. Auth Service creates one initial ADMIN on first startup only if no administrator exists. It never resets an existing account's password. The public registration form does not allow ADMIN.

Prepare the Kubernetes namespace, ConfigMap, and Secret for the Minikube context without printing secret values:

```powershell
pwsh ./setup-env.ps1 -ConfigureKubernetes -KubernetesContext minikube
```

If a matching Secret already exists, the setup script leaves it unchanged. If its values differ from `.env`, setup stops and reports mismatched key names without changing the existing Secret. Resolve credential rotation deliberately; do not overwrite existing database credentials. See [Environment configuration](docs/ENVIRONMENT.md).

## 4. Build and start

```powershell
pwsh ./scripts/deploy-minikube.ps1
```

The script starts Minikube if stopped, verifies Docker and Kubernetes readiness, builds and loads all eight images, preserves existing data, and applies infrastructure and applications in dependency order. It does not delete the cluster, namespace, PVCs, or databases.

To inspect a running Minikube installation without deploying or changing resources:

```powershell
pwsh ./start.ps1 -Status
pwsh ./start.ps1 -Logs
```

## 5. Open the application

Run each port-forward in a separate PowerShell terminal and keep the terminals open:

```powershell
kubectl --context minikube -n farmdirect port-forward service/frontend 30081:80
kubectl --context minikube -n farmdirect port-forward service/api-gateway 30080:8080
kubectl --context minikube -n farmdirect port-forward service/eureka-server 8761:8761
kubectl --context minikube -n farmdirect port-forward service/rabbitmq 15672:15672
```

- Frontend: http://localhost:30081
- API Gateway: http://localhost:30080
- Eureka: http://localhost:8761
- RabbitMQ management: http://localhost:15672

The frontend uses same-origin `/api` requests, which Nginx proxies to the Gateway. No frontend build-time environment variable is required for this setup. Any custom `VITE_API_URL` is public browser configuration and must never contain a secret.

## 6. Sign in as ADMIN and verify the demo

1. Open http://localhost:30081/login.
2. Enter `ADMIN_EMAIL` and `ADMIN_PASSWORD` from your private `.env`. Open the file in VS Code and paste the values into the form; setup tools do not print the password.
3. Open **Dashboard**. The ADMIN management dashboard lists pending and verified farmers, consumers, products, and orders; pending profiles have a **Verify farmer** action. **My Account** is a separate account-information page.
4. The first demo seed includes 3 farmers (2 verified and 1 pending), 3 consumers, and 9 products. Products are attached only to active, verified seeded farmers and include descriptions, prices, categories, and available stock.

These are profile/product records, not demo login accounts: no farmer or consumer passwords are created. To try registration, use **Create an account** from the frontend. New FARMER accounts need ADMIN verification before they can add products from their dashboard. CONSUMER accounts can browse, add produce to the basket, and check out.

Orders are not seeded. Creating an order through the normal application workflow is required to maintain product stock, order state, and RabbitMQ lifecycle events. Demo seeding does not modify inventory or publish events. See [API documentation](docs/api-documentation.md) for routes and request fields.

## 7. Persistence, demo seeding, and shutdown

The Kubernetes ConfigMap enables demo seeding. To disable future seed attempts after initial setup, change `FARMDIRECT_DEMO_SEED_ENABLED` to `"false"` in `k8s/configmaps/services.yaml`, apply the ConfigMap, and restart Farmer, Consumer, and Product Services so they reload the setting. Existing demo records are retained.

Back up `auth_db`, `farmer_db`, `consumer_db`, `product_db`, and `order_db` before maintenance. Store backups outside the repository in a protected location and test restores in isolation. Deleting a database, PVC, backing volume, or the `farmdirect` namespace can permanently remove accounts, profiles, products, and orders. MongoDB authentication is not configured in the current manifests; do not expose its Service outside the trusted local development cluster.

Stop only each port-forward with **Ctrl+C** in its terminal. Review [Deployment safe shutdown](docs/DEPLOYMENT.md#persistence-backup-and-safe-shutdown) before restarting, scaling, or deleting resources. For administrator rotation and detailed backup guidance, see [Environment configuration](docs/ENVIRONMENT.md#administrator-bootstrap-and-rotation) and [Deployment](docs/DEPLOYMENT.md#persistence-backup-and-safe-shutdown).
