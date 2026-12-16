# Minikube deployment

**Docker Compose is the cross-platform local run option; Minikube is the only supported Kubernetes deployment target for FarmDirect.** Use Docker Engine and the Compose plugin on Windows, macOS, or Linux. Docker Desktop may provide Docker Engine on Windows/macOS; Docker Desktop Kubernetes is not used. The Minikube deployment scripts use PowerShell 7 (`pwsh`) and support Windows, macOS, and Linux. Every Kubernetes operation in this guide explicitly targets `--context minikube`. The deployment script never deletes a namespace, PVC, database, or existing record.

## Required profile and tools

Use the existing Minikube profile with these settings:

| Setting | Value |
|---|---|
| Profile | `minikube` |
| Driver | `docker` |
| CPUs | 4 |
| Memory | 6144 MB |
| Disk | 30 GB |
| Kubernetes context | `minikube` |
| Namespace | `farmdirect` |

For Minikube, install Docker Engine, Minikube, `kubectl`, and PowerShell 7. Do not enable Docker Desktop Kubernetes for this workflow. Confirm tools and available Engine resources without switching the active kubectl context:

```powershell
Get-Command docker, minikube, kubectl
docker info
minikube version
kubectl version --client
kubectl config get-contexts
```

`scripts/deploy-minikube.ps1` starts the existing profile if it is stopped and then uses explicit `kubectl --context minikube` calls. It checks memory availability and waits until the Minikube node is Ready. Do not change the active kubectl context manually for deployment.

## Configure and deploy

From the repository root in PowerShell 7, create `.env` if missing, fill only placeholders, and review it privately:

```powershell
pwsh ./setup-env.ps1 -GenerateSecrets
code .env
```

The script preserves existing developer values and never prints secrets. Do not commit `.env` or paste it into logs/issues. If the Minikube Secret already exists and differs from `.env`, setup stops rather than replacing it. Resolve credential rotation deliberately; a Kubernetes Secret change does not change a database password stored on an existing PVC.

Configure the Minikube Secret and ConfigMap without deploying:

```powershell
pwsh ./setup-env.ps1 -ConfigureKubernetes -KubernetesContext minikube
```

Deploy with the single supported deployment command:

```powershell
pwsh ./scripts/deploy-minikube.ps1
```

The script checks Docker Engine, Minikube, `kubectl`, and available memory; starts the `minikube` profile with the required Docker driver settings if stopped; verifies the Minikube Kubernetes context and node readiness; configures the Secret and ConfigMap; builds seven backend images plus the frontend; loads all eight images into Minikube; then deploys in this order:

1. Namespace and persistent storage.
2. PostgreSQL, MongoDB, and MySQL; wait for PVC binding and database readiness.
3. Create only missing `consumer_db` and `auth_db` on an existing PostgreSQL data directory.
4. RabbitMQ and readiness.
5. Eureka, Auth, Farmer, Consumer, Product, Order, API Gateway, and Frontend, waiting for each Deployment before starting the next.
6. Final nodes, Deployments, Pods, Services, PVCs, and Endpoints summary.

All application images use the `farmdirect-*:local` names in `k8s/apps.yaml` and `imagePullPolicy: Never`; the script loads those images into Minikube and does not pull them from a registry. Build or load failures and unsuccessful rollouts stop the script. It does not use Docker Compose, does not run the resilience outage test, and never resets existing databases or deletes resources.

## Read-only verification and access

After deployment, inspect the target explicitly:

```powershell
kubectl --context minikube get nodes
kubectl --context minikube get deployments -n farmdirect
kubectl --context minikube get pods -n farmdirect
kubectl --context minikube get services -n farmdirect
kubectl --context minikube get pvc -n farmdirect
kubectl --context minikube get endpoints -n farmdirect
kubectl --context minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp
```

Expected: the Minikube node is Ready; all 12 Deployments (3 databases, RabbitMQ, and 8 application workloads) have their requested replicas available; the three database PVCs are Bound; and Services have ready endpoints. These are expected conditions, not evidence until the commands have run.

Run each port-forward in a separate terminal and keep it open:

```powershell
kubectl --context minikube -n farmdirect port-forward service/frontend 30081:80
kubectl --context minikube -n farmdirect port-forward service/api-gateway 30080:8080
kubectl --context minikube -n farmdirect port-forward service/eureka-server 8761:8761
kubectl --context minikube -n farmdirect port-forward service/rabbitmq 15672:15672
```

| Component | URL |
|---|---|
| Frontend | `http://localhost:30081` |
| API Gateway | `http://localhost:30080` |
| Eureka | `http://localhost:8761` |
| RabbitMQ management | `http://localhost:15672` |

Sign in to the frontend at `http://localhost:30081/login` with `ADMIN_EMAIL` and `ADMIN_PASSWORD` from the private `.env`. The first Auth Service startup creates the initial ADMIN only if none exists. Existing accounts/passwords are never overwritten. The admin dashboard can verify the pending demo farmer.

The ConfigMap enables idempotent demo seeding: 3 farmers (2 verified and 1 pending), 3 consumers, and 9 products attached to verified seeded farmers. These are profiles/listings, not login accounts. Orders are not seeded; create them through the application workflow to preserve inventory and messaging behavior. Set `FARMDIRECT_DEMO_SEED_ENABLED` to `"false"` in `k8s/configmaps/services.yaml` to disable future seed attempts; existing rows are retained.

## Persistence, backup, and safe shutdown

Database ownership and PVCs:

| Service | Database | PVC |
|---|---|---|
| Auth | PostgreSQL `auth_db` | `postgres-data` |
| Farmer | PostgreSQL `farmer_db` | `postgres-data` |
| Consumer | PostgreSQL `consumer_db` | `postgres-data` |
| Product | MongoDB `product_db` | `mongo-data` |
| Order | MySQL `order_db` | `mysql-data` |

Services access their own databases and use APIs/OpenFeign or RabbitMQ for cross-service communication. MongoDB authentication is not configured; do not expose its Service outside the trusted local evaluation environment. RabbitMQ currently has no PVC.

Before maintenance, back up all five databases using database-native tools (`pg_dump`, `mongodump`, and `mysqldump`) through an approved protected process. Store backups outside the repository and verify restore procedures against isolated databases. Never put passwords in shell history or backup files in the workspace.

Stop only port-forwards with Ctrl+C in their terminals. `.\start.ps1 -Status` and `.\start.ps1 -Logs` are read-only and Minikube-only; `.\start.ps1 -Build` builds local images but does not deploy. A planned application restart can be performed explicitly:

```powershell
kubectl --context minikube rollout restart deployment/order-service -n farmdirect
kubectl --context minikube rollout status deployment/order-service -n farmdirect --timeout=360s
```

Do not delete the `farmdirect` namespace, PVCs, PVs, or databases as a shutdown or troubleshooting shortcut. Those operations can permanently remove accounts, profiles, products, orders, and outbox records. Use [demo-guide.md](demo-guide.md) for the application walkthrough and [TROUBLESHOOTING.md](TROUBLESHOOTING.md) for diagnosis.
