# Deployment and safe stop/start

## Current deployment

FarmDirect can run locally through Docker Compose on Windows, macOS, or Linux. The college Kubernetes demo uses the Minikube profile `minikube` and namespace `farmdirect`. The PowerShell deployment scripts require PowerShell 7 and support all three host platforms. Do not recreate the profile, delete the namespace, or delete/replace PVCs. The required profile settings are Docker driver, 4 CPUs, 6144 MB memory, 30 GB configured disk.

## Start or resume

From PowerShell 7 at the repository root:

```powershell
minikube start -p minikube --driver=docker --cpus=4 --memory=6144 --disk-size=30g
kubectl --context=minikube get nodes
kubectl --context=minikube get deployments,pods,services,pvc,endpoints -n farmdirect
$deployments = (kubectl --context=minikube get deployments -n farmdirect -o json | ConvertFrom-Json).items
foreach ($deployment in $deployments) {
    kubectl --context=minikube rollout status "deployment/$($deployment.metadata.name)" -n farmdirect --timeout=360s
}
```

Starting a stopped profile does not recreate it. If using the deployment script for a deliberate code update, first review `.env`, ensure it matches the existing Secret, and confirm the script will use only the `minikube` context:

```powershell
.\scripts\deploy-minikube.ps1
```

The script checks the existing Secret and refuses a mismatch rather than replacing it. Never print `.env` or Secret data. Review image/build changes before deployment; database manifests are not needed for routine application code changes.

## Access

On Windows Docker driver, use persistent Minikube service tunnels:

```powershell
minikube service frontend -n farmdirect --url
minikube service api-gateway -n farmdirect --url
```

Leave each process/window open while using its URL. URLs can change after stopping the tunnel. The frontend's `/api` requests are proxied by Nginx to the internal API Gateway.

Alternative fixed local ports:

```powershell
kubectl --context=minikube port-forward -n farmdirect service/frontend 30081:80
kubectl --context=minikube port-forward -n farmdirect service/api-gateway 30080:8080
```

## Stop and resume

To stop the Minikube VM while retaining deployments and persistent data:

```powershell
minikube stop -p minikube
```

Resume using the start commands above. Do not use `minikube delete`, `kubectl delete namespace`, `kubectl delete pvc`, `docker compose down -v`, or the legacy cleanup script.

## Health and persistence checks

```powershell
kubectl --context=minikube get deployments,pods,services,endpoints,pvc -n farmdirect
kubectl --context=minikube get deployment -n farmdirect -o custom-columns=NAME:.metadata.name,READY:.status.readyReplicas,DESIRED:.spec.replicas
kubectl --context=minikube logs deployment/api-gateway -n farmdirect --since=10m
```

All 12 deployments should show 1/1 ready and all three PVCs should remain Bound. Database backup limitation is documented in [project status](FINAL-PROJECT-STATUS.md); take and verify complete fresh backups before maintenance.
