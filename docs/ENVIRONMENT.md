# Environment configuration

FarmDirect reads configuration from Spring's environment-variable placeholders, Docker Compose interpolation, Kubernetes ConfigMaps/Secrets, and (for the frontend) a Vite build-time variable. `.env` is a local Compose/setup input; Kubernetes does **not** load it automatically.

## Set up `.env`

From the repository root in PowerShell:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
code .env
.\setup-env.ps1 -GenerateSecrets
```

The setup script fills only blank/template values, preserves configured values, validates required variables, and does not print secrets. Review `.env` in VS Code. `.env` is ignored by `.gitignore`; never commit it, paste it into an issue, or publish it. You may instead create your own secure values and run `.\setup-env.ps1` to validate them.

`JWT_SECRET` must be Base64 encoding of at least 32 cryptographically random bytes. Generate one manually:

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $rng.GetBytes($bytes)
    [Convert]::ToBase64String($bytes)
} finally {
    $rng.Dispose()
    [Array]::Clear($bytes, 0, $bytes.Length)
}
```

Generate a different random secret for `INTERNAL_SERVICE_KEY`; it must be at least 32 UTF-8 bytes and is shared by the Gateway and trusted HTTP services. Database passwords and the RabbitMQ password should each be unique. The generator makes independent 32-byte Base64 values for the database/broker passwords too.

`ADMIN_EMAIL` defaults to the reserved example address `admin@example.invalid`; replace it with the address you want to use. `ADMIN_PASSWORD` is generated into the ignored `.env`. Both are provided to Auth Service through the Kubernetes Secret. Do not copy their values into terminal commands or tracked files.

## Complete variable inventory

Values marked **required** must be configured for the documented deployment path. “Code default” describes local Spring defaults; do not rely on development defaults in shared environments.

| Variable / key | Consumer(s) | Required | Secret? | Source and purpose |
|---|---|---:|---:|---|
| `JWT_SECRET` | Auth Service, API Gateway | Yes | Yes | `.env` for Compose; Kubernetes Secret key of the same name. Base64 HMAC key, at least 32 decoded bytes; Auth signs HS256 JWTs and Gateway verifies them. |
| `ADMIN_EMAIL` | Auth Service | Yes | No (stored in Secret for bootstrap) | `.env` / Kubernetes Secret. Normalized to lowercase for the one-time initial administrator bootstrap. |
| `ADMIN_PASSWORD` | Auth Service | Yes | Yes | `.env` / Kubernetes Secret. BCrypt-hashed at first creation; changing this value later does not reset an existing administrator password. |
| `INTERNAL_SERVICE_KEY` | API Gateway, Auth, Farmer, Consumer, Product, Order services | Yes | Yes | `.env` / Kubernetes Secret. Shared trusted-service request key; generate independently from the JWT key. |
| `AUTH_DB_PASSWORD` | Auth Service / `auth-db` in Compose | Yes for Compose | Yes | `.env`; password for Compose's separate PostgreSQL `auth_db`. Kubernetes maps Secret key `POSTGRES_PASSWORD` into the Auth container's `AUTH_DB_PASSWORD`; the `.env` value is not used by the Kubernetes deployment. |
| `POSTGRES_PASSWORD` | PostgreSQL containers; Auth, Farmer, Consumer services | Yes | Yes | `.env` / Kubernetes Secret. Compose gives it to the separate Farmer and Consumer Postgres containers. Kubernetes uses one Postgres instance with separate `farmer_db`, `consumer_db`, and `auth_db` databases. |
| `ORDER_DB_PASSWORD` | MySQL container, Order Service | Yes | Yes | `.env` / Kubernetes Secret; MySQL root password used by Order Service. |
| `RABBITMQ_USER` | RabbitMQ, Order Service, Consumer Service | Yes | Yes in practice | `.env` / Kubernetes Secret. Compose/Kubernetes initialize the broker with it; both AMQP clients use it. `.env.example` uses the non-secret development username `farmdirect`. |
| `RABBITMQ_PASSWORD` | RabbitMQ, Order Service, Consumer Service | Yes | Yes | `.env` / Kubernetes Secret. Broker default password and client password. |
| `AUTH_DB_HOST` | Auth Service | No (injected) | No | Compose sets `auth-db`; Kubernetes ConfigMap sets `postgres`; Spring local default is `localhost`. |
| `AUTH_DB_PORT` | Auth Service | No (injected) | No | Compose/Kubernetes set `5432`; local Spring default is `5434`. |
| `AUTH_DB_USER` | Auth Service | No (injected/default) | No | Kubernetes ConfigMap sets `postgres`; Compose and local Spring default to `postgres`. |
| `FARMER_DB_HOST` | Farmer Service | No (injected) | No | Compose sets `farmer-db`; Kubernetes ConfigMap sets `postgres`; local default is `localhost`. |
| `FARMER_DB_PORT` | Farmer Service | No (injected) | No | Compose/Kubernetes set `5432`; Spring default is `5432`. |
| `FARMER_DB_USER` | Farmer Service | No (injected/default) | No | Kubernetes Deployment sets `postgres`; Compose/local Spring default is `postgres`. |
| `FARMER_DB_PASSWORD` | Farmer Service | Yes at runtime | Yes | Compose passes `POSTGRES_PASSWORD`; Kubernetes maps Secret key `POSTGRES_PASSWORD`; local Spring has the development-only default `postgres`. |
| `CONSUMER_DB_HOST` | Consumer Service | No (injected) | No | Compose sets `consumer-db`; Kubernetes ConfigMap sets `postgres`; local default is `localhost`. |
| `CONSUMER_DB_PORT` | Consumer Service | No (injected) | No | Compose/Kubernetes set `5432`; local Spring default is `5433`. |
| `CONSUMER_DB_USER` | Consumer Service | No (injected/default) | No | Kubernetes Deployment sets `postgres`; Compose/local Spring default is `postgres`. |
| `CONSUMER_DB_PASSWORD` | Consumer Service | Yes at runtime | Yes | Compose passes `POSTGRES_PASSWORD`; Kubernetes maps Secret key `POSTGRES_PASSWORD`; local Spring has the development-only default `postgres`. |
| `ORDER_DB_HOST` | Order Service | No (injected) | No | Compose sets `order-db`; Kubernetes ConfigMap sets `mysql`; local default is `localhost`. |
| `ORDER_DB_PORT` | Order Service | No (injected) | No | Compose/Kubernetes set `3306`; local Spring default is `3306`. |
| `ORDER_DB_USER` | Order Service | No (injected/default) | No | Kubernetes Deployment sets `root`; Compose/local Spring default is `root`. |
| `MONGO_URI` | Product Service | No (injected/default) | No | Compose sets `mongodb://product-db:27017/product_db`; Kubernetes ConfigMap sets `mongodb://mongodb:27017/product_db`; local default is `mongodb://localhost:27017/product_db`. MongoDB has no authentication configured; Compose publishes port `27017` to the host. |
| `RABBITMQ_HOST` | Order Service, Consumer Service | No (injected/default) | No | Compose sets `rabbitmq`; Kubernetes ConfigMap sets `rabbitmq`; local default is `localhost`. |
| `RABBITMQ_PORT` | Order Service, Consumer Service | No (injected/default) | No | Kubernetes ConfigMap sets `5672`; local Spring default is `5672`. Compose uses the same default. |
| `EUREKA_URL` | Auth, Gateway, Farmer, Consumer, Product, Order services | No (injected/default) | No | Compose/Kubernetes set `http://eureka-server:8761/eureka`; local Spring default is `http://localhost:8761/eureka`. |
| `EUREKA_INSTANCE_PREFER_IP_ADDRESS` | Eureka clients in Kubernetes | No | No | Kubernetes ConfigMap sets `true` so registry entries use routable pod IP addresses. |
| `SPRING_PROFILES_ACTIVE` | Kubernetes application containers | No | No | ConfigMap sets `kubernetes`. There is currently no `application-kubernetes.yml`; the profile is not a separate configuration overlay at present. |
| `FARMDIRECT_DEMO_SEED_ENABLED` | Farmer, Consumer, Product Services | No | No | Kubernetes ConfigMap sets `true` for initial demo seeding. The code default is `false`; set the ConfigMap value to `false` after the initial seed to disable future seed attempts. Existing seed rows are never removed. |
| `VITE_API_URL` | Frontend image build | No | No | Optional Vite build argument/environment value. Defaults to `/api`; Nginx proxies `/api/` to `api-gateway:8080`. `frontend/vite.config.ts` proxies `/api` to `http://127.0.0.1:38081` during `npm run dev`, stripping the `/api` prefix. `start.ps1 -Build` forwards the current PowerShell `$env:VITE_API_URL` when set; root `.env` is not loaded as a frontend build environment. Never put secrets in `VITE_*` variables; they are embedded in browser assets. See [the browser demonstration steps](demo-guide.md#14-complete-browser-demonstration-using-the-local-vite-frontend). |
| `MODULE` | Root Dockerfile build | Yes for that Docker build | No | Docker build argument selecting one of the seven Maven modules: `auth-service`, `eureka-server`, `api-gateway`, `farmer-service`, `consumer-service`, `product-service`, or `order-service`. |
| `POSTGRES_DB`, `POSTGRES_USER` | PostgreSQL container entrypoint | No (fixed) | No / No | Compose/Kubernetes set database/user values in their manifests; not developer `.env` variables in this project. K8s initializes `farmer_db`; mounted SQL creates `consumer_db` and `auth_db` on first initialization. |
| `MYSQL_DATABASE`, `MYSQL_ROOT_PASSWORD` | MySQL container entrypoint | No (derived) | `MYSQL_ROOT_PASSWORD`: Yes | `MYSQL_DATABASE=order_db`; root password is supplied from `ORDER_DB_PASSWORD` in Compose/Kubernetes. |
| `RABBITMQ_DEFAULT_USER`, `RABBITMQ_DEFAULT_PASS` | RabbitMQ container entrypoint | No (derived) | `RABBITMQ_DEFAULT_PASS`: Yes | Derived from `RABBITMQ_USER` and `RABBITMQ_PASSWORD` in Compose/Kubernetes. |

Compose also sets fixed service-container variables such as `RABBITMQ_DEFAULT_USER`, `RABBITMQ_DEFAULT_PASS`, `POSTGRES_DB`, and `MYSQL_DATABASE`; these are derived/fixed in `docker-compose.yml`, not additional values to add to `.env`. The keys in `k8s/secrets/secrets.yaml.example` are illustrative placeholders only. Do not apply that example; `setup-env.ps1 -ConfigureKubernetes` creates the Secret from the developer's ignored `.env`.

## Configure Kubernetes without exposing secrets

`setup-env.ps1 -ConfigureKubernetes` targets only the `minikube` Kubernetes context:

```powershell
.\setup-env.ps1 -ConfigureKubernetes -KubernetesContext minikube
```

The script checks that the Minikube context is reachable, then inspects an existing Secret before applying resources. If it differs from `.env`, it reports only mismatched key names and stops before applying the namespace, ConfigMap, or Secret. If it matches, the Secret remains unchanged; if absent, the script ensures the `farmdirect` namespace, applies the checked-in non-sensitive `k8s/configmaps/services.yaml`, and creates `farmdirect-secrets` from `.env`. It never writes a generated Secret manifest to disk, prints values, or deletes resources. `start.ps1` cannot deploy Kubernetes workloads and its status/log operations are Minikube-only. Review and perform credential rotation as a separate planned operation; changing a database Secret alone does not change the password already stored in an initialized database.

The Kubernetes Secret contains `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `POSTGRES_PASSWORD`, `ORDER_DB_PASSWORD`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `JWT_SECRET`, and `INTERNAL_SERVICE_KEY`. Kubernetes Secret data is Base64-encoded, not automatically encrypted by the manifest; restrict local cluster access and do not commit generated credentials. The ConfigMap contains service DNS names, ports, Eureka settings, the Spring profile, and the demo-seed toggle. Application Deployment references and ConfigMap/Secret keys are defined in `k8s/apps.yaml`, `k8s/configmaps/services.yaml`, `k8s/databases/postgres.yaml`, and `k8s/messaging/rabbitmq.yaml`.

## Administrator bootstrap and rotation

Auth Service takes `ADMIN_EMAIL` and `ADMIN_PASSWORD` from the Secret. On startup it serializes bootstrap attempts with a PostgreSQL transaction-scoped advisory lock, checks whether an ADMIN already exists, and inserts one enabled ADMIN only when none exists. The email is trimmed and normalized to lowercase; the password uses the existing BCrypt `PasswordEncoder`. Existing accounts are not modified. If the configured email is already occupied by a non-ADMIN account and there is no ADMIN yet, Auth Service fails startup rather than promoting or replacing that account. The public registration endpoint continues to reject ADMIN.

Sign in through the frontend at `http://localhost:30081/login` after starting the Minikube port-forward (`kubectl --context minikube -n farmdirect port-forward service/frontend 30081:80`). Read the configured email and password privately from your ignored `.env`; the password is never printed by `setup-env.ps1` or the application. Open **Dashboard** to see the ADMIN management page and verify a farmer whose status is pending. **My Account** is a separate page that displays the authenticated ADMIN identity.

There is no self-service password-change or reset endpoint in the current application. To rotate an existing administrator password safely:

1. Make and verify a protected backup of `auth_db`.
2. Use an audited operator-only utility that uses the same BCrypt encoder to generate the replacement hash without logging or displaying the plaintext password/hash.
3. Use a parameterized database update restricted to the intended `ADMIN` email and role; verify exactly one row changed. Never paste the plaintext into SQL or place the hash in a checked-in file.
4. Update the private `.env` and Kubernetes Secret to the new password using your approved secret-handling process, and verify frontend login. Changing the Secret alone does **not** change an existing stored hash because bootstrap is intentionally create-only.

Do not delete `auth_db` or its PVC to rotate credentials. That can remove all accounts and is not required for password rotation.

## Demo records, backups, and deletion safety

With `FARMDIRECT_DEMO_SEED_ENABLED=true`, the service-local initializers add three farmers (two verified, one pending), three consumers, and nine products. Stable seed keys/business keys make reruns skip existing records; a conflicting user-owned unique phone/email is left unchanged. Farmer rows carry their demo owner email and consumer rows carry their demo email, so Auth Service's existing ownership checks remain in force when profile linking is used. Product seeding goes through Product Service validation and is restricted to active, verified seeded farmers. Seeded profile records do not include login credentials or create Auth accounts. The product marketplace displays seeded listings; users can create normal profiles through the frontend. Orders are not seeded because order creation spans Consumer, Product, Order, Farmer, and RabbitMQ; create them through the normal application workflow to preserve stock and event behavior.

To disable later attempts, change `FARMDIRECT_DEMO_SEED_ENABLED` to `"false"` in `k8s/configmaps/services.yaml`, apply that ConfigMap, and restart the Farmer, Consumer, and Product Deployments to reload the environment. This only disables future insertion; it does not delete data. Back up all five databases (`auth_db`, `farmer_db`, `consumer_db`, `product_db`, and `order_db`) before maintenance, store backups outside the repository in a protected location, and verify restores in an isolated environment. The PVCs in `k8s/databases/storage.yaml` hold the database files. Deleting PVCs, databases, or the namespace can permanently remove accounts, profiles, products, and orders. MongoDB currently has no authentication configured; keep it on a trusted local development cluster and do not expose it externally.

## Docker and local development

Docker Compose reads `.env` for substitutions in `docker-compose.yml`; Spring services receive environment overrides from each Compose service definition. The root Dockerfile uses the `MODULE` build argument. The frontend Dockerfile accepts `VITE_API_URL` at build time.

The Kubernetes frontend image defaults to `/api`, which the included Nginx configuration proxies to `api-gateway:8080`; this is the recommended setup and requires no build-time environment configuration. To build for a different public API base URL, set the value in the same PowerShell session before running `.\start.ps1 -Build`:

```powershell
$env:VITE_API_URL = 'https://api.example.invalid/api'
.\start.ps1 -Build
Remove-Item Env:VITE_API_URL
```

This only affects the built frontend image; changing it requires rebuilding that image and redeploying the frontend. The value is public and included in browser JavaScript, so never use it for credentials or private endpoints. The Docker build contexts exclude `.env*` files; the root `.env` is not automatically loaded as a Vite build environment. For a direct Docker build, use `docker build --build-arg VITE_API_URL=/api --tag farmdirect-frontend:local .\frontend`.

For local Maven/Node execution, Spring service defaults are in each module's `src/main/resources/application.yml`. Set overrides in the current PowerShell session if your local service/database ports differ, for example `$env:AUTH_DB_HOST = 'localhost'`. The Vite development server proxies `/api` to the API Gateway at `http://127.0.0.1:38081`; keep the Gateway port-forward running. The Kubernetes frontend/Nginx API configuration remains `/api` to `api-gateway:8080`.

## Missing values and safe rotation

Run `.\setup-env.ps1` to validate presence and formats without printing values. Placeholder names are printed, never their associated values. `.\start.ps1` validates `.env` and confirms the existing Kubernetes Secret matches before deployment. An `ImagePullBackOff` is not fixed by changing credentials; check image tags and local image availability separately.

Rotate one credential at a time in a maintenance window: back up relevant data, update the underlying database/broker account, update the Kubernetes Secret and `.env` through an approved secret manager/process, restart only the dependent deployments, and verify health and authentication. Do not rerun `setup-env.ps1 -GenerateSecrets` against an existing configured `.env`; it preserves non-placeholder values. Do not delete PVCs to change a password.
