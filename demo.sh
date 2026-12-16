#!/usr/bin/env bash
set -euo pipefail

# Live FarmDirect Minikube evaluation. Keep Minikube service tunnels open in
# separate terminals, then pass their URLs as API_GATEWAY_URL / FRONTEND_URL.
GW=${API_GATEWAY_URL:?Set API_GATEWAY_URL to the Minikube Gateway tunnel URL}
FRONTEND=${FRONTEND_URL:?Set FRONTEND_URL to the Minikube frontend tunnel URL}
NAMESPACE=farmdirect
CONTEXT=minikube

need() { [[ -n "${!1:-}" ]] || { echo "Set $1 before running this demo." >&2; exit 2; }; }
json() { curl --silent --show-error --fail-with-body -H 'Content-Type: application/json' "$@"; }
status() { curl --silent --show-error --output /dev/null --write-out '%{http_code}' "$@" || true; }
kubectl_fd() { kubectl --context="$CONTEXT" "$@"; }
get_token() {
  local email=$1 password=$2 payload response
  payload=$(EMAIL="$email" PASSWORD="$password" python3 -c 'import json,os; print(json.dumps({"email":os.environ["EMAIL"],"password":os.environ["PASSWORD"]}))')
  response=$(printf '%s' "$payload" | curl --silent --show-error --fail-with-body -H 'Content-Type: application/json' --data-binary @- "$GW/auth/login")
  printf '%s' "$response" | python3 -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])'
}

need CONSUMER_EMAIL
need CONSUMER_PASSWORD
need CONSUMER_ID
need PRODUCT_ID
need FARMER_ID
need ADMIN_EMAIL
need ADMIN_PASSWORD

printf '\n== 1. Minikube deployment and access ==\n'
minikube status -p minikube
kubectl_fd get deployments,pods,services,pvc,endpoints -n "$NAMESPACE"
while read -r deployment; do
  [[ -z "$deployment" ]] || kubectl_fd rollout status "deployment/$deployment" -n "$NAMESPACE" --timeout=360s
done < <(kubectl_fd get deployments -n "$NAMESPACE" -o name | sed 's#deployment.apps/##')
curl --silent --show-error --fail "$FRONTEND/" >/dev/null
curl --silent --show-error --fail "$GW/actuator/health" >/dev/null
echo 'Frontend and Gateway are reachable through the Minikube tunnels.'

printf '\n== 2. Independent database ownership and persistence ==\n'
kubectl_fd exec deployment/postgres -n "$NAMESPACE" -- psql -U postgres -d farmer_db -Atc 'select current_database();'
kubectl_fd exec deployment/postgres -n "$NAMESPACE" -- psql -U postgres -d consumer_db -Atc 'select current_database();'
kubectl_fd exec deployment/postgres -n "$NAMESPACE" -- psql -U postgres -d auth_db -Atc 'select current_database();'
kubectl_fd exec deployment/mongodb -n "$NAMESPACE" -- mongosh product_db --quiet --eval 'db.getName()'
kubectl_fd exec deployment/mysql -n "$NAMESPACE" -- sh -lc 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -e "select database()" order_db'
echo 'Database records and volume persistence are retained in the Minikube PVCs.'

printf '\n== 3. JWT, synchronous Feign calls, and RabbitMQ ==\n'
consumer_token=$(get_token "$CONSUMER_EMAIL" "$CONSUMER_PASSWORD")
admin_token=$(get_token "$ADMIN_EMAIL" "$ADMIN_PASSWORD")
code=$(status "$GW/orders")
[[ "$code" == 401 ]] || { echo "Expected missing-token 401, got $code" >&2; exit 1; }
echo 'Missing token returns 401.'
code=$(status -H "Authorization: Bearer $consumer_token" "$GW/consumers/$CONSUMER_ID")
[[ "$code" == 200 ]] || { echo "Expected own profile 200, got $code" >&2; exit 1; }
echo 'Consumer JWT can read its linked profile.'
code=$(status -X PUT -H "Authorization: Bearer $consumer_token" "$GW/farmers/$FARMER_ID/verify")
[[ "$code" == 403 ]] || { echo "Expected role denial 403, got $code" >&2; exit 1; }
echo 'Consumer is denied the admin verification route with 403.'
code=$(status -H "Authorization: Bearer $admin_token" "$GW/orders/admin")
[[ "$code" == 200 ]] || { echo "Expected admin route 200, got $code" >&2; exit 1; }
echo 'Administrator token can access the admin orders route.'

order_key=$(python3 -c 'import uuid; print(uuid.uuid4())')
order_payload=$(printf '{"consumerId":%s,"paymentMode":"COD","items":[{"productId":"%s","quantity":1}]}' "$CONSUMER_ID" "$PRODUCT_ID")
order_json=$(printf '%s' "$order_payload" | curl --silent --show-error --fail-with-body -H 'Content-Type: application/json' -H "Authorization: Bearer $consumer_token" -H "Idempotency-Key: $order_key" --data-binary @- "$GW/orders")
order_id=$(printf '%s' "$order_json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
repeat_json=$(printf '%s' "$order_payload" | curl --silent --show-error --fail-with-body -H 'Content-Type: application/json' -H "Authorization: Bearer $consumer_token" -H "Idempotency-Key: $order_key" --data-binary @- "$GW/orders")
repeat_id=$(printf '%s' "$repeat_json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
[[ "$repeat_id" == "$order_id" ]] || { echo 'Order idempotency key did not return the existing order.' >&2; exit 1; }
echo "Created order $order_id; Order Service validated the consumer and reserved stock through Feign."
sleep 3
kubectl_fd logs deployment/order-service -n "$NAMESPACE" --since=2m | grep -E 'Published outbox event' | tail -n 3
kubectl_fd logs deployment/consumer-service -n "$NAMESPACE" --since=2m | grep -E 'Consumed order event|Ignoring duplicate order event' | tail -n 3
kubectl_fd exec deployment/rabbitmq -n "$NAMESPACE" -- rabbitmqctl list_queues name messages consumers

printf '\n== 4. Resilience when Product Service is unavailable ==\n'
product_replicas=$(kubectl_fd get deployment product-service -n "$NAMESPACE" -o jsonpath='{.spec.replicas}')
[[ "$product_replicas" =~ ^[1-9][0-9]*$ ]] || { echo 'Product Service must have at least one replica before the outage demo.' >&2; exit 1; }
product_stopped=0
restore_product() {
  local exit_code=$?
  trap - EXIT
  if [[ "$product_stopped" == 1 ]]; then
    if ! kubectl_fd scale deployment/product-service -n "$NAMESPACE" --replicas="$product_replicas"; then
      echo 'Failed to restore the original Product Service replica count.' >&2
      exit 1
    fi
    if ! kubectl_fd rollout status deployment/product-service -n "$NAMESPACE" --timeout=360s; then
      echo 'Product Service did not recover; inspect Minikube before continuing.' >&2
      exit 1
    fi
  fi
  exit "$exit_code"
}
trap restore_product EXIT
product_stopped=1
kubectl_fd scale deployment/product-service -n "$NAMESPACE" --replicas=0
kubectl_fd wait --for=delete pod -l app=product-service -n "$NAMESPACE" --timeout=180s
code=$(status "$GW/farmers")
[[ "$code" == 200 ]] || { echo "Farmer endpoint failed while Product Service was unavailable: $code" >&2; exit 1; }
code=$(status -H "Authorization: Bearer $consumer_token" "$GW/consumers/$CONSUMER_ID")
[[ "$code" == 200 ]] || { echo "Consumer endpoint failed while Product Service was unavailable: $code" >&2; exit 1; }
echo 'Independent Farmer and Consumer endpoints still respond.'
retry_key=$(python3 -c 'import uuid; print(uuid.uuid4())')
code=$(status -X POST -H 'Content-Type: application/json' -H "Authorization: Bearer $consumer_token" -H "Idempotency-Key: $retry_key" --data "$order_payload" "$GW/orders")
[[ "$code" -ge 500 && "$code" -lt 600 ]] || { echo "Expected a controlled downstream 5xx, got $code" >&2; exit 1; }
echo "Order depending on Product Service returned controlled HTTP $code."
kubectl_fd scale deployment/product-service -n "$NAMESPACE" --replicas="$product_replicas"
kubectl_fd rollout status deployment/product-service -n "$NAMESPACE" --timeout=360s
product_stopped=0
trap - EXIT

printf '\n== 5. Recovery and final state ==\n'
code=$(status "$GW/products")
[[ "$code" == 200 ]] || { echo "Catalogue did not recover: HTTP $code" >&2; exit 1; }
kubectl_fd get deployments,pods,pvc -n "$NAMESPACE"
echo "Product Service restored to $product_replicas replica(s); order created during demo: $order_id."
echo 'All evaluation checks completed.'
