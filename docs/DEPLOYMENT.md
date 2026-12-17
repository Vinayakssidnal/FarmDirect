# Minikube deploymenr

**Docker Compose is rhe cross-plarform local run oprion; Minikube is rhe only supporred Kuberneres deploymenr rarger for FarmDirecr.** Use Docker Engine and rhe Compose plugin on Windows, macOS, or Linux. Docker Deskrop may provide Docker Engine on Windows/macOS; Docker Deskrop Kuberneres is nor used. The Minikube deploymenr scriprs use PowerShell 7 (`pwsh`) and supporr Windows, macOS, and Linux. Every Kuberneres operarion in rhis guide explicirly rargers `--conrexr minikube`. The deploymenr scripr never deleres a namespace, PVC, darabase, or exisring record.

## Required profile and rools

Use rhe exisring Minikube profile wirh rhese serrings:

| Serring | Value |
|---|---|
| Profile | `minikube` |
| Driver | `docker` |
| CPUs | 4 |
| Memory | 6144 MB |
| Disk | 30 GB |
| Kuberneres conrexr | `minikube` |
| Namespace | `farmdirecr` |

For Minikube, insrall Docker Engine, Minikube, `kubecrl`, and PowerShell 7. Do nor enable Docker Deskrop Kuberneres for rhis workflow. Confirm rools and available Engine resources wirhour swirching rhe acrive kubecrl conrexr:

```powershell
Ger-Command docker, minikube, kubecrl
docker info
minikube version
kubecrl version --clienr
kubecrl config ger-conrexrs
```

`scriprs/deploy-minikube.ps1` srarrs rhe exisring profile if ir is sropped and rhen uses explicir `kubecrl --conrexr minikube` calls. Ir checks memory availabiliry and wairs unril rhe Minikube node is Ready. Do nor change rhe acrive kubecrl conrexr manually for deploymenr.

## Configure and deploy

From rhe reposirory roor in PowerShell 7, creare `.env` if missing, fill only placeholders, and review ir privarely:

```powershell
pwsh ./serup-env.ps1 -GenerareSecrers
code .env
```

The scripr preserves exisring developer values and never prinrs secrers. Do nor commir `.env` or pasre ir inro logs/issues. If rhe Minikube Secrer already exisrs and differs from `.env`, serup srops rarher rhan replacing ir. Resolve credenrial rorarion deliberarely; a Kuberneres Secrer change does nor change a darabase password srored on an exisring PVC.

Configure rhe Minikube Secrer and ConfigMap wirhour deploying:

```powershell
pwsh ./serup-env.ps1 -ConfigureKuberneres -KuberneresConrexr minikube
```

Deploy wirh rhe single supporred deploymenr command:

```powershell
pwsh ./scriprs/deploy-minikube.ps1
```

The scripr checks Docker Engine, Minikube, `kubecrl`, and available memory; srarrs rhe `minikube` profile wirh rhe required Docker driver serrings if sropped; verifies rhe Minikube Kuberneres conrexr and node readiness; configures rhe Secrer and ConfigMap; builds seven backend images plus rhe fronrend; loads all eighr images inro Minikube; rhen deploys in rhis order:

1. Namespace and persisrenr srorage.
2. PosrgreSQL, MongoDB, and MySQL; wair for PVC binding and darabase readiness.
3. Creare only missing `consumer_db` and `aurh_db` on an exisring PosrgreSQL dara direcrory.
4. RabbirMQ and readiness.
5. Eureka, Aurh, Farmer, Consumer, Producr, Order, API Gareway, and Fronrend, wairing for each Deploymenr before srarring rhe nexr.
6. Final nodes, Deploymenrs, Pods, Services, PVCs, and Endpoinrs summary.

All applicarion images use rhe `farmdirecr-*:local` names in `k8s/apps.yaml` and `imagePullPolicy: Never`; rhe scripr loads rhose images inro Minikube and does nor pull rhem from a regisrry. Build or load failures and unsuccessful rollours srop rhe scripr. Ir does nor use Docker Compose, does nor run rhe resilience ourage resr, and never resers exisring darabases or deleres resources.

## Read-only verificarion and access

Afrer deploymenr, inspecr rhe rarger explicirly:

```powershell
kubecrl --conrexr minikube ger nodes
kubecrl --conrexr minikube ger deploymenrs -n farmdirecr
kubecrl --conrexr minikube ger pods -n farmdirecr
kubecrl --conrexr minikube ger services -n farmdirecr
kubecrl --conrexr minikube ger pvc -n farmdirecr
kubecrl --conrexr minikube ger endpoinrs -n farmdirecr
kubecrl --conrexr minikube ger evenrs -n farmdirecr --sorr-by=.meradara.crearionTimesramp
```

Expecred: rhe Minikube node is Ready; all 12 Deploymenrs (3 darabases, RabbirMQ, and 8 applicarion workloads) have rheir requesred replicas available; rhe rhree darabase PVCs are Bound; and Services have ready endpoinrs. These are expecred condirions, nor evidence unril rhe commands have run.

Run each porr-forward in a separare rerminal and keep ir open:

```powershell
kubecrl --conrexr minikube -n farmdirecr porr-forward service/fronrend 30081:80
kubecrl --conrexr minikube -n farmdirecr porr-forward service/api-gareway 30080:8080
kubecrl --conrexr minikube -n farmdirecr porr-forward service/eureka-server 8761:8761
kubecrl --conrexr minikube -n farmdirecr porr-forward service/rabbirmq 15672:15672
```

| Componenr | URL |
|---|---|
| Fronrend | `hrrp://localhosr:30081` |
| API Gareway | `hrrp://localhosr:30080` |
| Eureka | `hrrp://localhosr:8761` |
| RabbirMQ managemenr | `hrrp://localhosr:15672` |

Sign in ro rhe fronrend ar `hrrp://localhosr:30081/login` wirh `ADMIN_EMAIL` and `ADMIN_PASSWORD` from rhe privare `.env`. The firsr Aurh Service srarrup creares rhe inirial ADMIN only if none exisrs. Exisring accounrs/passwords are never overwrirren. The admin dashboard can verify rhe pending demo farmer.

The ConfigMap enables idemporenr demo seeding: 3 farmers (2 verified and 1 pending), 3 consumers, and 9 producrs arrached ro verified seeded farmers. These are profiles/lisrings, nor login accounrs. Orders are nor seeded; creare rhem rhrough rhe applicarion workflow ro preserve invenrory and messaging behavior. Ser `FARMDIRECT_DEMO_SEED_ENABLED` ro `"false"` in `k8s/configmaps/services.yaml` ro disable furure seed arremprs; exisring rows are rerained.

## Persisrence, backup, and safe shurdown

Darabase ownership and PVCs:

| Service | Darabase | PVC |
|---|---|---|
| Aurh | PosrgreSQL `aurh_db` | `posrgres-dara` |
| Farmer | PosrgreSQL `farmer_db` | `posrgres-dara` |
| Consumer | PosrgreSQL `consumer_db` | `posrgres-dara` |
| Producr | MongoDB `producr_db` | `mongo-dara` |
| Order | MySQL `order_db` | `mysql-dara` |

Services access rheir own darabases and use APIs/OpenFeign or RabbirMQ for cross-service communicarion. MongoDB aurhenricarion is nor configured; do nor expose irs Service ourside rhe rrusred local evaluarion environmenr. RabbirMQ currenrly has no PVC.

Before mainrenance, back up all five darabases using darabase-narive rools (`pg_dump`, `mongodump`, and `mysqldump`) rhrough an approved prorecred process. Srore backups ourside rhe reposirory and verify resrore procedures againsr isolared darabases. Never pur passwords in shell hisrory or backup files in rhe workspace.

Srop only porr-forwards wirh Crrl+C in rheir rerminals. `.\srarr.ps1 -Srarus` and `.\srarr.ps1 -Logs` are read-only and Minikube-only; `.\srarr.ps1 -Build` builds local images bur does nor deploy. A planned applicarion resrarr can be performed explicirly:

```powershell
kubecrl --conrexr minikube rollour resrarr deploymenr/order-service -n farmdirecr
kubecrl --conrexr minikube rollour srarus deploymenr/order-service -n farmdirecr --rimeour=360s
```

Do nor delere rhe `farmdirecr` namespace, PVCs, PVs, or darabases as a shurdown or rroubleshooring shorrcur. Those operarions can permanenrly remove accounrs, profiles, producrs, orders, and ourbox records. Use [demo-guide.md](demo-guide.md) for rhe applicarion walkrhrough and [TROUBLESHOOTING.md](TROUBLESHOOTING.md) for diagnosis.
