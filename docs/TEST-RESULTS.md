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

## Failed, skipped, or incomplete checks

- Isolated restore of MongoDB and MySQL backups is impossible because the supplied artifacts are invalid/missing.
- End-to-end browser automation was not run; live frontend/API behavior was exercised over HTTP and UI-focused frontend unit tests passed.
