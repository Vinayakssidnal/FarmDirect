# FarmDirect test results

**Run date:** 3 December 2026 (Asia/Kolkata)

## Automated checks

| Check | Result | Details |
|---|---|---|
| Maven reactor `mvn -s .mvn-settings.xml -B clean verify` | PASS | 8 modules; 67 tests; zero failures, errors, or skipped tests. |
| Frontend `npm test -- --run` | PASS | 4 test files; 12 tests passed, including authentication, checkout failure handling, and protected-route behavior. |
| Frontend `npm run build` | PASS | Vite production bundle generated successfully. |
| `docker compose config --quiet` | PASS | Compose configuration parsed successfully; no values were printed. |
| Docker image build | PASS | Gateway, Auth, Farmer, Consumer, Product, Order, Frontend built. |
| Kubernetes client dry-run validation | PASS | `kubectl --context=minikube apply --dry-run=client -R -f k8s/ -o name` recursively validated application, namespace, ConfigMap, database, PVC, and RabbitMQ resources without applying them. |
| Demo script syntax | PASS | `bash -n demo.sh` using the installed Git Bash; the script itself was not executed because it performs live orders and a controlled service outage. |

## Frontend photo update build

**Run date:** 4 December 2026 (Asia/Kolkata)

- Command: `Set-Location frontend; npm run build`
- Result: **PASS** — TypeScript check and Vite production build completed successfully.
- The generated frontend bundle includes `public/farmdirect-field.jpg`, the Pexels photo used by the Marketplace hero, sign-in/registration panel, and dashboard headers.
- This verifies the local production build only. No Docker image was rebuilt and no Minikube deployment was changed for this update.

## Live Minikube checks

- Minikube profile: `minikube`, Docker driver, Kubernetes 1.35.1, 4 CPUs, 6144 MB, configured disk 30 GB. Profile was started, not recreated.
- Deployment state after rollout: all seven rebuilt app images were loaded and rolled out sequentially; 12/12 Deployments were 1/1 ready; PVCs `postgres-data`, `mongo-data`, and `mysql-data` remained Bound.
- Eureka `/eureka/apps` returned HTTP 200 with six client services registered and UP.
- Post-rollout Gateway `/actuator/health`: HTTP 200, status UP. Frontend and `/products` served HTTP 200 via Minikube service tunnels.
- Business workflow records were added without modifying seeded records: farmer profile 4 (`[test farmer account]`), product `6b10fca9b591dd55279538c8`, consumer profile 4 (`[test consumer account]`), and order 1. Order persisted, reserved 0.5 kg (remaining stock 2.5 kg), reached DELIVERED, and received a five-star review.
- RabbitMQ workflow: three order lifecycle events published from the transactional outbox and consumed; consumer DB contained three distinct event IDs for order 1, and all three outbox entries had publication timestamps. Broker consumer was active; queue and DLQ had no pending messages at inspection.
- Security: post-rollout missing token 401; existing administrator login and admin-only orders route succeeded. Earlier live workflow verified consumer ownership violation 403, consumer admin-operation denial 403, public ADMIN registration rejection, and forged identity headers without token.
- Resilience: Product Service scaled from 1 to 0 and restored to 1. Farmer and Consumer remained available (HTTP 200 each); a dependent order returned HTTP 503. No outage order was persisted. Product browsing recovered; order count and stock remained unchanged.
- Additional resilience records retained: Consumer profile 5 (`Resilience Check 24b5fb9698`, `[test account]`) from the earlier check, and profile 6 (`Minikube resilience test`, `[test account]`) from the final 503 check. Neither has an outage order.
- Persistence counts after final check: Auth `auth_users` 5; Farmer profiles 4; Consumer profiles 6; MongoDB products 10; MySQL orders 1 (status DELIVERED); MySQL outbox 3/3 marked published. Test product `6b10fca9b591dd55279538c8` retained 2.5 kg available stock.
- RabbitMQ after rollout: `consumer.order-events` messages 0, consumers 1; DLQ messages 0, consumers 0.

## Backup checks

See [backup integrity report](FINAL-PROJECT-STATUS.md#backup-integrity-findings). The MongoDB artifact is invalid, PostgreSQL artifact restores only two empty DBs and no tables/data, and MySQL has no backup. The isolated PostgreSQL test did not connect to or mutate live databases.

## Failed, skipped, or incomplete checks

- Isolated restore of MongoDB and MySQL backups is impossible because the supplied artifacts are invalid/missing.
- End-to-end browser automation was not run; live frontend/API behavior was exercised over HTTP and UI-focused frontend unit tests passed.
