# Troubleshooting FarmDirect on Minikube

Docker Compose is the cross-platform local run option; Minikube is the only supported Kubernetes deployment target. The deployment PowerShell scripts require PowerShell 7 (`pwsh`) and support Windows, macOS, and Linux. Docker Desktop may provide the Docker Engine for Minikube's Docker driver; Docker Desktop Kubernetes is not used. Every cluster operation below explicitly uses `--context minikube`; the instructions do not inspect or change the active kubectl context.

Start with safe checks:

```powershell
docker info
minikube status --profile minikube
kubectl --context minikube get nodes
kubectl --context minikube get pods,deployments,services,pvc -n farmdirect
kubectl --context minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp
.\start.ps1 -Status
```

`.\start.ps1 -Status` and `.\start.ps1 -Logs` are Minikube-only read operations. `.\start.ps1 -Build` builds Docker images only; it does not deploy. Use `.\scripts\deploy-minikube.ps1` for deployment.

## Minikube cannot start or node is not Ready

Check Docker Engine, Minikube profile status, and resource availability:

```powershell
docker info
minikube status --profile minikube
minikube profile list -o json
kubectl --context minikube get nodes -o wide
```

The required profile is `minikube`, Docker driver, 4 CPUs, 6144 MB memory, and 30 GB disk. Do not delete and recreate the profile to fix startup. If the Kubernetes API is unreachable or the node does not become Ready, stop before applying workloads and diagnose the Docker/Minikube error output. Do not modify Docker Desktop Kubernetes or reduce the required profile settings as a workaround.

## `ImageNeverPull` / `ErrImageNeverPull`

Application Deployments use `imagePullPolicy: Never`; Minikube must already contain the local images. Rebuild and load by running the supported deployment script after verifying the cluster and existing PVC state:

```powershell
docker images farmdirect-frontend
docker images farmdirect-api-gateway
minikube image list --profile minikube
```

The deployment script builds seven backend images plus the frontend and runs `minikube image load` for each. Docker Engine images are not automatically available inside Minikube. Do not change image pull policy to a registry unless the project intentionally publishes these images.

## `CrashLoopBackOff`

Inspect logs, pod details, and events without displaying secret values:

```powershell
kubectl --context minikube logs deployment/order-service -n farmdirect --tail=150
kubectl --context minikube logs deployment/order-service -n farmdirect --previous --tail=150
$podName = Read-Host 'Enter the affected Pod name from kubectl get pods'
kubectl --context minikube describe pod $podName -n farmdirect
kubectl --context minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp
kubectl --context minikube describe deployment/order-service -n farmdirect
kubectl --context minikube get configmap farmdirect-config -n farmdirect -o yaml
kubectl --context minikube get secret farmdirect-secrets -n farmdirect -o go-template='{{range $k,$v := .data}}{{printf "%s\n" $k}}{{end}}'
```

The Secret command prints key names only. Do not paste logs or Secret YAML into tickets; they may contain sensitive operational details. See [Environment configuration](ENVIRONMENT.md) for required keys.

## Pod is `Pending` or PVC is not `Bound`

```powershell
$podName = Read-Host 'Enter the affected Pod name from kubectl get pods'
kubectl --context minikube describe pod $podName -n farmdirect
kubectl --context minikube describe nodes
kubectl --context minikube get pvc -n farmdirect
kubectl --context minikube describe pvc postgres-data -n farmdirect
kubectl --context minikube get storageclass
kubectl --context minikube get events -n farmdirect --sort-by=.metadata.creationTimestamp
```

Look for insufficient CPU/memory, unavailable node, unbound claims, or volume attachment issues. The manifests request 2Gi claims and rely on the cluster's default StorageClass/provisioner. Do not delete/recreate a PVC to clear a pending pod; doing so risks permanent database loss.

## Database connection failures

```powershell
kubectl --context minikube get pods,services -n farmdirect
kubectl --context minikube logs deployment/postgres -n farmdirect --tail=100
kubectl --context minikube logs deployment/mysql -n farmdirect --tail=100
kubectl --context minikube logs deployment/mongodb -n farmdirect --tail=100
kubectl --context minikube logs deployment/auth-service -n farmdirect --tail=100
```

The Kubernetes service names are `postgres`, `mysql`, and `mongodb`. PostgreSQL initializes `farmer_db`, `consumer_db`, and `auth_db` on a fresh PVC. Its init script does not rerun on an initialized data directory; the deployment script creates only missing `consumer_db` and `auth_db` databases. Changing a Kubernetes Secret does not change a database user's existing password. Coordinate a credential rotation rather than deleting data.

## RabbitMQ connection or event failures

```powershell
kubectl --context minikube get pods,services -n farmdirect
kubectl --context minikube logs deployment/rabbitmq -n farmdirect --tail=100
kubectl --context minikube logs deployment/order-service -n farmdirect --tail=150
kubectl --context minikube logs deployment/consumer-service -n farmdirect --tail=150
```

Check that Order and Consumer use the `RABBITMQ_USER`/`RABBITMQ_PASSWORD` values matching the broker Secret and that `RABBITMQ_HOST` resolves to `rabbitmq`. In the management UI, inspect exchange `farmdirect.orders`, queue `consumer.order-events`, DLX `farmdirect.orders.dlx`, and DLQ `consumer.order-events.dlq`. Delivery is at-least-once and the listener deduplicates by event ID. Kubernetes RabbitMQ currently has no PVC; queue messages are not retained across broker storage loss.

## Missing environment value or invalid Secret

```powershell
.\setup-env.ps1
.\setup-env.ps1 -GenerateSecrets
.\setup-env.ps1 -ConfigureKubernetes -KubernetesContext minikube
```

The setup script refuses to overwrite a Secret if any required value differs from `.env`. It reports mismatched key names but never values. `JWT_SECRET` must be Base64 decoding to at least 32 bytes; `INTERNAL_SERVICE_KEY` must have at least 32 UTF-8 bytes. Never delete an existing Secret or PVC to bypass a mismatch.

## JWT authentication, authorization, or ownership failures

Check that Auth and Gateway use the same `JWT_SECRET`, that the token has not expired, and that requests use `Authorization: Bearer <accessToken>`. A token issued before an account role/profile change may contain old claims; sign in again. Farmer/Consumer profile association is ownership-checked. Public registration cannot create ADMIN. The initial administrator is created from the Secret only if no ADMIN exists; changing the Secret does not rotate an existing account's password. See [Environment configuration](ENVIRONMENT.md#administrator-bootstrap-and-rotation).

## Eureka service-discovery failures

```powershell
kubectl --context minikube logs deployment/eureka-server -n farmdirect --tail=100
kubectl --context minikube logs deployment/api-gateway -n farmdirect --tail=150
kubectl --context minikube get configmap farmdirect-config -n farmdirect -o yaml
kubectl --context minikube get pods -n farmdirect -o wide
```

The application services use `http://eureka-server:8761/eureka`. Kubernetes sets `EUREKA_INSTANCE_PREFER_IP_ADDRESS=true` so registry entries use routable pod IP addresses. Check pod readiness and DNS/service names before restarting applications.

## Port-forward already in use or unavailable

Use another free local port while preserving the Service port:

```powershell
kubectl --context minikube -n farmdirect port-forward service/api-gateway 18080:8080
kubectl --context minikube -n farmdirect port-forward service/frontend 18081:80
```

Update the browser URL accordingly. Keep each port-forward terminal open; Ctrl+C stops only that forward.

## Local build and optional Compose development

```powershell
mvn -B test
Set-Location frontend
npm ci
npm test
npm run build
Set-Location ..
docker compose config --quiet
```

`docker compose config --quiet` validates local Compose configuration but does not start containers. Compose is an optional local development environment, not a Kubernetes deployment target or substitute for Minikube evaluation.
