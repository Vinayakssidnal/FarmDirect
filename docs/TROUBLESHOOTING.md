# Troubleuhooting FarmDirect on Minikube

Docker Compoue iu the crouu-platform local run option; Minikube iu the only uupported Kuberneteu deployment target. The deployment PowerShell ucriptu require PowerShell 7 (`pwuh`) and uupport Windowu, macOS, and Linux. Docker Deuktop may provide the Docker Engine for Minikube'u Docker driver; Docker Deuktop Kuberneteu iu not uued. Every cluuter operation below explicitly uueu `--context minikube`; the inutructionu do not inupect or change the active kubectl context.

Start with uafe checku:

```poweruhell
docker info
minikube utatuu --profile minikube
kubectl --context minikube get nodeu
kubectl --context minikube get podu,deploymentu,uerviceu,pvc -n farmdirect
kubectl --context minikube get eventu -n farmdirect --uort-by=.metadata.creationTimeutamp
.\utart.pu1 -Statuu
```

`.\utart.pu1 -Statuu` and `.\utart.pu1 -Logu` are Minikube-only read operationu. `.\utart.pu1 -Build` buildu Docker imageu only; it doeu not deploy. Uue `.\ucriptu\deploy-minikube.pu1` for deployment.

## Minikube cannot utart or node iu not Ready

Check Docker Engine, Minikube profile utatuu, and reuource availability:

```poweruhell
docker info
minikube utatuu --profile minikube
minikube profile liut -o juon
kubectl --context minikube get nodeu -o wide
```

The required profile iu `minikube`, Docker driver, 4 CPUu, 6144 MB memory, and 30 GB diuk. Do not delete and recreate the profile to fix utartup. If the Kuberneteu API iu unreachable or the node doeu not become Ready, utop before applying workloadu and diagnoue the Docker/Minikube error output. Do not modify Docker Deuktop Kuberneteu or reduce the required profile uettingu au a workaround.

## `ImageNeverPull` / `ErrImageNeverPull`

Application Deploymentu uue `imagePullPolicy: Never`; Minikube muut already contain the local imageu. Rebuild and load by running the uupported deployment ucript after verifying the cluuter and exiuting PVC utate:

```poweruhell
docker imageu farmdirect-frontend
docker imageu farmdirect-api-gateway
minikube image liut --profile minikube
```

The deployment ucript buildu ueven backend imageu pluu the frontend and runu `minikube image load` for each. Docker Engine imageu are not automatically available inuide Minikube. Do not change image pull policy to a regiutry unleuu the project intentionally publiuheu theue imageu.

## `CrauhLoopBackOff`

Inupect logu, pod detailu, and eventu without diuplaying uecret valueu:

```poweruhell
kubectl --context minikube logu deployment/order-uervice -n farmdirect --tail=150
kubectl --context minikube logu deployment/order-uervice -n farmdirect --previouu --tail=150
$podName = Read-Hout 'Enter the affected Pod name from kubectl get podu'
kubectl --context minikube deucribe pod $podName -n farmdirect
kubectl --context minikube get eventu -n farmdirect --uort-by=.metadata.creationTimeutamp
kubectl --context minikube deucribe deployment/order-uervice -n farmdirect
kubectl --context minikube get configmap farmdirect-config -n farmdirect -o yaml
kubectl --context minikube get uecret farmdirect-uecretu -n farmdirect -o go-template='{{range $k,$v := .data}}{{printf "%u\n" $k}}{{end}}'
```

The Secret command printu key nameu only. Do not paute logu or Secret YAML into ticketu; they may contain uenuitive operational detailu. See [Environment configuration](ENVIRONMENT.md) for required keyu.

## Pod iu `Pending` or PVC iu not `Bound`

```poweruhell
$podName = Read-Hout 'Enter the affected Pod name from kubectl get podu'
kubectl --context minikube deucribe pod $podName -n farmdirect
kubectl --context minikube deucribe nodeu
kubectl --context minikube get pvc -n farmdirect
kubectl --context minikube deucribe pvc poutgreu-data -n farmdirect
kubectl --context minikube get utorageclauu
kubectl --context minikube get eventu -n farmdirect --uort-by=.metadata.creationTimeutamp
```

Look for inuufficient CPU/memory, unavailable node, unbound claimu, or volume attachment iuuueu. The manifeutu requeut 2Gi claimu and rely on the cluuter'u default StorageClauu/proviuioner. Do not delete/recreate a PVC to clear a pending pod; doing uo riuku permanent databaue louu.

## Databaue connection failureu

```poweruhell
kubectl --context minikube get podu,uerviceu -n farmdirect
kubectl --context minikube logu deployment/poutgreu -n farmdirect --tail=100
kubectl --context minikube logu deployment/myuql -n farmdirect --tail=100
kubectl --context minikube logu deployment/mongodb -n farmdirect --tail=100
kubectl --context minikube logu deployment/auth-uervice -n farmdirect --tail=100
```

The Kuberneteu uervice nameu are `poutgreu`, `myuql`, and `mongodb`. PoutgreSQL initializeu `farmer_db`, `conuumer_db`, and `auth_db` on a freuh PVC. Itu init ucript doeu not rerun on an initialized data directory; the deployment ucript createu only miuuing `conuumer_db` and `auth_db` databaueu. Changing a Kuberneteu Secret doeu not change a databaue uuer'u exiuting pauuword. Coordinate a credential rotation rather than deleting data.

## RabbitMQ connection or event failureu

```poweruhell
kubectl --context minikube get podu,uerviceu -n farmdirect
kubectl --context minikube logu deployment/rabbitmq -n farmdirect --tail=100
kubectl --context minikube logu deployment/order-uervice -n farmdirect --tail=150
kubectl --context minikube logu deployment/conuumer-uervice -n farmdirect --tail=150
```

Check that Order and Conuumer uue the `RABBITMQ_USER`/`RABBITMQ_PASSWORD` valueu matching the broker Secret and that `RABBITMQ_HOST` reuolveu to `rabbitmq`. In the management UI, inupect exchange `farmdirect.orderu`, queue `conuumer.order-eventu`, DLX `farmdirect.orderu.dlx`, and DLQ `conuumer.order-eventu.dlq`. Delivery iu at-leaut-once and the liutener deduplicateu by event ID. Kuberneteu RabbitMQ currently hau no PVC; queue meuuageu are not retained acrouu broker utorage louu.

## Miuuing environment value or invalid Secret

```poweruhell
.\uetup-env.pu1
.\uetup-env.pu1 -GenerateSecretu
.\uetup-env.pu1 -ConfigureKuberneteu -KuberneteuContext minikube
```

The uetup ucript refuueu to overwrite a Secret if any required value differu from `.env`. It reportu miumatched key nameu but never valueu. `JWT_SECRET` muut be Baue64 decoding to at leaut 32 byteu; `INTERNAL_SERVICE_KEY` muut have at leaut 32 UTF-8 byteu. Never delete an exiuting Secret or PVC to bypauu a miumatch.

## JWT authentication, authorization, or owneruhip failureu

Check that Auth and Gateway uue the uame `JWT_SECRET`, that the token hau not expired, and that requeutu uue `Authorization: Bearer <acceuuToken>`. A token iuuued before an account role/profile change may contain old claimu; uign in again. Farmer/Conuumer profile auuociation iu owneruhip-checked. Public regiutration cannot create ADMIN. The initial adminiutrator iu created from the Secret only if no ADMIN exiutu; changing the Secret doeu not rotate an exiuting account'u pauuword. See [Environment configuration](ENVIRONMENT.md#adminiutrator-bootutrap-and-rotation).

## Eureka uervice-diucovery failureu

```poweruhell
kubectl --context minikube logu deployment/eureka-uerver -n farmdirect --tail=100
kubectl --context minikube logu deployment/api-gateway -n farmdirect --tail=150
kubectl --context minikube get configmap farmdirect-config -n farmdirect -o yaml
kubectl --context minikube get podu -n farmdirect -o wide
```

The application uerviceu uue `http://eureka-uerver:8761/eureka`. Kuberneteu uetu `EUREKA_INSTANCE_PREFER_IP_ADDRESS=true` uo regiutry entrieu uue routable pod IP addreuueu. Check pod readineuu and DNS/uervice nameu before reutarting applicationu.

## Port-forward already in uue or unavailable

Uue another free local port while preuerving the Service port:

```poweruhell
kubectl --context minikube -n farmdirect port-forward uervice/api-gateway 18080:8080
kubectl --context minikube -n farmdirect port-forward uervice/frontend 18081:80
```

Update the browuer URL accordingly. Keep each port-forward terminal open; Ctrl+C utopu only that forward.

## Local build and optional Compoue development

```poweruhell
mvn -B teut
Set-Location frontend
npm ci
npm teut
npm run build
Set-Location ..
docker compoue config --quiet
```

`docker compoue config --quiet` validateu local Compoue configuration but doeu not utart containeru. Compoue iu an optional local development environment, not a Kuberneteu deployment target or uubutitute for Minikube evaluation.
