#!/usr/bin/env bash
# Smart Clinic on Kubernetes (K3s). Like the Docker setup, everything reads the single config file .env.
#
#   bash deploy/k8s/k8s.sh install      # once: K3s (+ cert-manager on a server). Asks for your sudo password.
#   bash deploy/k8s/k8s.sh deploy       # build the app, load .env into the cluster, start or update everything
#   bash deploy/k8s/k8s.sh deploy --no-build   # same, but reuse the images built last time
#   bash deploy/k8s/k8s.sh status       # what is running
#   bash deploy/k8s/k8s.sh url          # the address to open
#   bash deploy/k8s/k8s.sh logs [api|web|mongo|valkey|rabbitmq|seaweedfs|clamav|ngrok|whisper|ollama]
#   bash deploy/k8s/k8s.sh mail         # the email viewer (Mailpit) at http://localhost:8025
#   bash deploy/k8s/k8s.sh scale 3      # number of API copies
#   bash deploy/k8s/k8s.sh migrate      # copy the database and uploaded files from the Docker setup
#   bash deploy/k8s/k8s.sh backup       # run the daily backup now
#   bash deploy/k8s/k8s.sh restore-test # restore the newest backup into a throw-away database now (Admin → Integrity)
#   bash deploy/k8s/k8s.sh errors       # GlitchTip crash reports at http://localhost:8000   (needs K8S_OPS=true)
#   bash deploy/k8s/k8s.sh status-page  # Uptime Kuma at http://localhost:3001                (needs K8S_OPS=true)
#   bash deploy/k8s/k8s.sh stop | start # stop the whole cluster to free memory (data is kept) / start it again
#   bash deploy/k8s/k8s.sh realtime     # repair live updates ("Broker not available"): RabbitMQ user/rights/STOMP
#   bash deploy/k8s/k8s.sh domains      # route the clinics' own verified web addresses here (+ HTTPS on a server)
#   bash deploy/k8s/k8s.sh argocd       # optional: install Argo CD (deploys from Git; see deploy/k8s/README.md)
#   bash deploy/k8s/k8s.sh uninstall    # remove K3s and ALL cluster data (asks first)
#
# Settings in .env (all optional):
#   K8S_MODE=wsl      one test machine (default)  |  server  = real servers with your domain and HTTPS
#   K8S_CLAMAV=true   false leaves out the virus scanner (saves ~2 GB memory; testing only)
#   K8S_OPS=false     true adds GlitchTip (crash reports) and Uptime Kuma (uptime checks, status page), ~1 GB
#   K8S_REGISTRY=     server mode with several machines: image registry to push to, e.g. registry.example.com/clinic
#   K8S_MONGO_*, K8S_VALKEY_PASSWORD, K8S_RABBITMQ_PASSWORD, K8S_S3_*: generated on the first deploy — keep them.
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/lib-env.sh
K8S=deploy/k8s
GEN=$K8S/.generated
[[ -f "$HOME/.kube/config" ]] && export KUBECONFIG="$HOME/.kube/config"
CERT_MANAGER_VERSION="${CERT_MANAGER_VERSION:-v1.18.2}"
ARGOCD_VERSION="${ARGOCD_VERSION:-stable}"
DATA=smart-clinic-data
APP=smart-clinic
AI=smart-clinic-ai

say()  { printf '\033[1;34m▸ %s\033[0m\n' "$*"; }
warn() { printf '\033[1;33m! %s\033[0m\n' "$*"; }
die()  { printf '\033[1;31m✗ %s\033[0m\n' "$*" >&2; exit 1; }

mode() { local m; m="$(env_get K8S_MODE)"; m="${m:-wsl}"; [[ "$m" == wsl || "$m" == server ]] || die "K8S_MODE must be wsl or server (is '$m')"; echo "$m"; }
is_true() { [[ "$(echo "${1:-}" | tr '[:upper:]' '[:lower:]')" == true ]]; }

need_env() {
  [[ -f .env ]] || die "No .env yet — run: bash scripts/configure.sh"
  for k in JWT_SECRET FIELD_ENCRYPTION_KEY IDENTITY_HMAC_KEY PAYMENT_SANDBOX_SECRET; do
    [[ -n "$(env_get "$k")" ]] || die "$k is empty in .env — run: bash scripts/configure.sh"
  done
}
need_cluster() {
  command -v kubectl >/dev/null 2>&1 && kubectl get nodes >/dev/null 2>&1 \
    || die "No cluster reachable — run: bash deploy/k8s/k8s.sh install   (or 'start' if you stopped it)"
}
# Generated once, stored in .env, never changed afterwards (changing them would lock the app out of its data).
ensure_generated() { [[ -n "$(env_get "$1")" ]] || { env_set "$1" "$(rand_alnum "$2")"; echo "  generated $1 (saved in .env)"; }; }
# Create or update a secret without ever printing its values.
apply_secret() { local ns=$1 name=$2; shift 2; kubectl -n "$ns" create secret generic "$name" "$@" --dry-run=client -o yaml | kubectl apply -f - >/dev/null; }
apply_configmap() { local ns=$1 name=$2; shift 2; kubectl -n "$ns" create configmap "$name" "$@" --dry-run=client -o yaml | kubectl apply -f - >/dev/null; }
backup_root() { local d; d="$(env_get BACKUP_DIR)"; d="${d:-./backups}"; mkdir -p "$d"; (cd "$d" && pwd); }
pod_cidr() { local c; c="$(env_get K8S_POD_CIDR)"; echo "${c:-10.42.0.0/16}"; }   # K3s default

public_url() {
  local d; d="$(env_get APP_DOMAIN)"
  if [[ "$(mode)" == server ]]; then echo "https://$d"
  elif [[ -n "$d" && -n "$(env_get NGROK_AUTHTOKEN)" ]]; then echo "https://$d"
  else echo "http://localhost"; fi
}

traefik_config() {
  # Traefik is K3s's built-in entry point. No time limit on reading requests (large uploads, live connections).
  # Test machine: the ngrok pod is trusted to pass on the visitor's IP. Server: keep the visitor's IP (Local policy).
  local trusted=""
  [[ "$(mode)" == wsl ]] && trusted="
        forwardedHeaders:
          trustedIPs: [\"$(pod_cidr)\"]"
  cat <<EOF
apiVersion: helm.cattle.io/v1
kind: HelmChartConfig
metadata:
  name: traefik
  namespace: kube-system
spec:
  valuesContent: |-
    ports:
      web:${trusted}
        transport:
          respondingTimeouts:
            readTimeout: 0
      websecure:
        transport:
          respondingTimeouts:
            readTimeout: 0
    service:
      spec:
        externalTrafficPolicy: Local
EOF
}

cmd_install() {
  need_env
  [[ "$(ps -p 1 -o comm= 2>/dev/null)" == systemd ]] || die "systemd is off. In WSL add to /etc/wsl.conf:  [boot]  systemd=true   then in Windows PowerShell: wsl --shutdown"
  local mem; mem=$(awk '/MemTotal/ {printf "%d", $2/1024/1024}' /proc/meminfo)
  (( mem >= 8 )) || warn "This machine has ${mem} GB of memory; 8 GB or more is recommended (set K8S_CLAMAV=false in .env to save ~2 GB)."
  if ! command -v k3s >/dev/null 2>&1; then
    say "Installing K3s (Kubernetes by the CNCF, Apache 2.0). Secrets are stored encrypted."
    curl -sfL https://get.k3s.io | INSTALL_K3S_EXEC="server --secrets-encryption --write-kubeconfig-mode 600" sh -
  else
    say "K3s is already installed: $(k3s --version | head -1)"
    if ! systemctl is-active --quiet k3s; then
      say "K3s was stopped — starting it"
      sudo systemctl start k3s
    fi
  fi
  say "Giving your user access to the cluster (~/.kube/config)"
  mkdir -p "$HOME/.kube"
  sudo cp /etc/rancher/k3s/k3s.yaml "$HOME/.kube/config"
  sudo chown "$(id -u):$(id -g)" "$HOME/.kube/config"; chmod 600 "$HOME/.kube/config"
  export KUBECONFIG="$HOME/.kube/config"
  kubectl wait --for=condition=Ready node --all --timeout=300s >/dev/null
  mkdir -p "$GEN"
  traefik_config > "$GEN/traefik-config.yaml"
  kubectl apply -f "$GEN/traefik-config.yaml" >/dev/null
  if [[ "$(mode)" == server ]]; then
    say "Installing cert-manager $CERT_MANAGER_VERSION (free HTTPS certificates from Let's Encrypt)"
    kubectl apply -f "https://github.com/cert-manager/cert-manager/releases/download/$CERT_MANAGER_VERSION/cert-manager.yaml" >/dev/null
    kubectl -n cert-manager rollout status deploy/cert-manager-webhook --timeout=300s
  fi
  say "Cluster ready. Next: bash deploy/k8s/k8s.sh deploy"
}

build_images() {
  local tag=$1 reg; reg="$(env_get K8S_REGISTRY)"
  command -v docker >/dev/null 2>&1 || die "Docker is needed to build the images."
  say "Building the API image (first time 5-15 min)"
  docker build -t "smart-clinic-api:$tag" backend/smart-clinic-api
  say "Building the web image"
  docker build -t "smart-clinic-web:$tag" -f frontend/web/Dockerfile .
  if [[ -n "$reg" ]]; then
    say "Pushing to $reg"
    for i in api web; do docker tag "smart-clinic-$i:$tag" "$reg/smart-clinic-$i:$tag"; docker push "$reg/smart-clinic-$i:$tag"; done
  else
    say "Loading the images into K3s (asks for your sudo password)"
    docker save "smart-clinic-api:$tag" "smart-clinic-web:$tag" | sudo k3s ctr -n k8s.io images import - >/dev/null
  fi
  echo "$tag" > "$GEN/last-tag"
}

write_secrets() {
  local m=$1 url=$2 members=$3
  say "Loading settings from .env into the cluster"
  ensure_generated K8S_MONGO_ROOT_PASSWORD 32
  ensure_generated K8S_MONGO_APP_PASSWORD 32
  ensure_generated K8S_MONGO_KEYFILE 96
  ensure_generated K8S_VALKEY_PASSWORD 32
  ensure_generated K8S_RABBITMQ_PASSWORD 32
  ensure_generated K8S_S3_ACCESS_KEY 20
  ensure_generated K8S_S3_SECRET_KEY 40

  # Your .env as it is (paid services stay as you set them), minus empty values (so the defaults apply, as in
  # Docker) and minus what only the Docker/cluster setup itself uses.
  local envfile; envfile="$(mktemp)"
  tr -d '\r' < .env | grep -E '^[A-Za-z_][A-Za-z0-9_]*=' \
    | grep -vE '^(K8S_[A-Z0-9_]*|NGROK_AUTHTOKEN|APP_DOMAIN|COMPOSE_PROFILES|BACKUP_[A-Z_]*|OPENSEARCH_[A-Z_]*|MONITORING_ENABLED|METRICS_PORT|VOICE_MEMORY_LIMIT|VOICE_CPUS|VOICE_MODEL|WEB_BASE_URL|ALLOWED_ORIGINS)=' \
    | awk -F= 'length($0) > length($1) + 1' \
    | sed -E "s/^([^=]+)=\"(.*)\"$/\1=\2/; s/^([^=]+)='(.*)'$/\1=\2/" > "$envfile"
  apply_secret "$APP" smart-clinic-env --from-env-file="$envfile"
  rm -f "$envfile"

  local hosts="" i origins="$url"
  for ((i = 0; i < members; i++)); do hosts+="${hosts:+,}mongo-$i.mongo.$DATA.svc.cluster.local:27017"; done
  [[ "$m" == wsl && "$url" != http://localhost ]] && origins="$url,http://localhost"
  apply_secret "$APP" smart-clinic-cluster \
    --from-literal=MONGODB_URI="mongodb://app:$(env_get K8S_MONGO_APP_PASSWORD)@$hosts/smart_clinic_db?replicaSet=rs0&authSource=smart_clinic_db" \
    --from-literal=VALKEY_PASSWORD="$(env_get K8S_VALKEY_PASSWORD)" \
    --from-literal=S3_ACCESS_KEY="$(env_get K8S_S3_ACCESS_KEY)" \
    --from-literal=S3_SECRET_KEY="$(env_get K8S_S3_SECRET_KEY)" \
    --from-literal=RABBITMQ_USER=smart-clinic \
    --from-literal=RABBITMQ_PASSWORD="$(env_get K8S_RABBITMQ_PASSWORD)" \
    --from-literal=WEB_BASE_URL="$url" \
    --from-literal=ALLOWED_ORIGINS="$origins"

  apply_secret "$DATA" mongo \
    --from-literal=root-password="$(env_get K8S_MONGO_ROOT_PASSWORD)" \
    --from-literal=app-password="$(env_get K8S_MONGO_APP_PASSWORD)" \
    --from-literal=keyfile="$(env_get K8S_MONGO_KEYFILE)"
  apply_secret "$DATA" valkey --from-literal=password="$(env_get K8S_VALKEY_PASSWORD)"
  apply_secret "$DATA" rabbitmq --from-literal=username=smart-clinic --from-literal=password="$(env_get K8S_RABBITMQ_PASSWORD)"
  local s3json
  s3json="{\"identities\":[{\"name\":\"smart-clinic\",\"credentials\":[{\"accessKey\":\"$(env_get K8S_S3_ACCESS_KEY)\",\"secretKey\":\"$(env_get K8S_S3_SECRET_KEY)\"}],\"actions\":[\"Admin\",\"Read\",\"Write\",\"List\",\"Tagging\"]}]}"
  apply_secret "$DATA" seaweedfs --from-literal=s3.json="$s3json" \
    --from-literal=access-key="$(env_get K8S_S3_ACCESS_KEY)" --from-literal=secret-key="$(env_get K8S_S3_SECRET_KEY)"
  if is_true "$(env_get K8S_OPS)"; then
    ensure_generated K8S_GLITCHTIP_DB_PASSWORD 32
    ensure_generated K8S_GLITCHTIP_SECRET_KEY 50
    kubectl apply -f "$K8S/components/ops/namespace.yaml" >/dev/null
    apply_secret smart-clinic-ops glitchtip --from-literal=db-password="$(env_get K8S_GLITCHTIP_DB_PASSWORD)"
    apply_secret smart-clinic-ops glitchtip-env \
      --from-literal=DATABASE_URL="postgres://glitchtip:$(env_get K8S_GLITCHTIP_DB_PASSWORD)@glitchtip-db:5432/glitchtip" \
      --from-literal=SECRET_KEY="$(env_get K8S_GLITCHTIP_SECRET_KEY)" \
      --from-literal=GLITCHTIP_DOMAIN="http://localhost:8000" \
      --from-literal=DEFAULT_FROM_EMAIL="errors@smartclinic.local" \
      --from-literal=EMAIL_URL="smtp://mailpit.smart-clinic.svc.cluster.local:1025" \
      --from-literal=REDIS_URL="redis://127.0.0.1:6379/0"
  fi
  if [[ -n "$(env_get NGROK_AUTHTOKEN)" && -n "$(env_get APP_DOMAIN)" ]]; then
    apply_secret "$APP" ngrok --from-literal=NGROK_AUTHTOKEN="$(env_get NGROK_AUTHTOKEN)" --from-literal=APP_DOMAIN="$(env_get APP_DOMAIN)"
  fi

  local dns; dns="$(kubectl -n kube-system get svc kube-dns -o jsonpath='{.spec.clusterIP}')"
  apply_configmap "$APP" cluster-info --from-literal=DNS_IP="$dns" --from-literal=POD_CIDR="$(pod_cidr)"
  local vm; vm="$(env_get VOICE_MODEL)"
  apply_configmap "$AI" ai-settings --from-literal=VOICE_MODEL="${vm:-small}"
}

write_kustomization() {
  local m=$1 tag=$2 reg comps=() c backups bh keep domain email
  reg="$(env_get K8S_REGISTRY)"
  is_true "$(env_get VOICE_ENABLED)" && comps+=(voice)
  if is_true "$(env_get AI_INTERNAL_ENABLED)"; then
    local u; u="$(env_get AI_INTERNAL_BASE_URL)"
    [[ -z "$u" || "$u" == *ollama:11434* ]] && comps+=(ollama)
  fi
  [[ "$m" == wsl && -n "$(env_get NGROK_AUTHTOKEN)" && -n "$(env_get APP_DOMAIN)" ]] && comps+=(ngrok)
  [[ "$(env_get K8S_CLAMAV)" == false ]] && comps+=(without-clamav)
  is_true "$(env_get K8S_OPS)" && comps+=(ops)
  is_true "$(env_get DICOM_ENABLED)" && comps+=(dicom)
  backups="$(backup_root)/k8s"; mkdir -p "$backups"
  bh="$(env_get BACKUP_HOUR)"; keep="$(env_get BACKUP_KEEP_DAYS)"
  {
    echo "# Generated by deploy/k8s/k8s.sh deploy from .env — rewritten on every deploy, don't edit."
    echo "apiVersion: kustomize.config.k8s.io/v1beta1"
    echo "kind: Kustomization"
    echo "resources:"
    echo "  - ../overlays/$m"
    if ((${#comps[@]})); then echo "components:"; for c in "${comps[@]}"; do echo "  - ../components/$c"; done; fi
    echo "images:"
    for c in api web; do
      echo "  - name: smart-clinic-$c"
      echo "    newName: ${reg:+$reg/}smart-clinic-$c"
      echo "    newTag: \"$tag\""
    done
    cat <<EOF
patches:
  - target: { kind: CronJob, name: backup }
    patch: |
      - { op: replace, path: /spec/schedule, value: "0 ${bh:-2} * * *" }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/volumes/0/hostPath/path, value: "$backups" }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/securityContext/runAsUser, value: $(id -u) }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/securityContext/runAsGroup, value: $(id -g) }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/initContainers/0/env/0/value, value: "${keep:-14}" }
  - target: { kind: CronJob, name: restore-test }
    patch: |
      - { op: replace, path: /spec/schedule, value: "30 $(( (${bh:-2} + 1) % 24 )) * * *" }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/volumes/0/hostPath/path, value: "$backups" }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/securityContext/runAsUser, value: $(id -u) }
      - { op: replace, path: /spec/jobTemplate/spec/template/spec/securityContext/runAsGroup, value: $(id -g) }
EOF
    if [[ "$m" == server ]]; then
      domain="$(env_get APP_DOMAIN)"
      cat <<EOF
  - target: { kind: Ingress, name: smart-clinic }
    patch: |
      - { op: add, path: /metadata/annotations, value: { cert-manager.io/cluster-issuer: letsencrypt } }
      - { op: add, path: /spec/rules/0/host, value: "$domain" }
      - { op: add, path: /spec/tls, value: [ { hosts: [ "$domain" ], secretName: smart-clinic-tls } ] }
EOF
    fi
  } > "$GEN/kustomization.yaml"
  if [[ "$m" == server ]]; then
    email="$(env_get PLATFORM_ADMIN_EMAILS)"; email="${email%%,*}"
    cat > "$GEN/cluster-issuer.yaml" <<EOF
apiVersion: cert-manager.io/v1
kind: ClusterIssuer
metadata:
  name: letsencrypt
spec:
  acme:
    email: $email
    server: https://acme-v02.api.letsencrypt.org/directory
    privateKeySecretRef: { name: letsencrypt-account }
    solvers:
      - http01:
          ingress: { ingressClassName: traefik }
EOF
  fi
  printf '%s\n' "${comps[@]:-}"
}

remove_unused() { # parts switched off in .env since the last deploy (their stored data is kept)
  local on=" $* "
  [[ "$on" == *" voice "* ]] || { kubectl -n "$AI" delete deploy/whisper svc/whisper --ignore-not-found >/dev/null; kubectl -n "$APP" delete svc/whisper --ignore-not-found >/dev/null; }
  [[ "$on" == *" ollama "* ]] || { kubectl -n "$AI" delete deploy/ollama svc/ollama --ignore-not-found >/dev/null; kubectl -n "$APP" delete svc/ollama --ignore-not-found >/dev/null; }
  [[ "$on" == *" ngrok "* ]] || kubectl -n "$APP" delete deploy/ngrok --ignore-not-found >/dev/null
  [[ "$on" == *" ops "* ]] || kubectl -n smart-clinic-ops delete deploy/glitchtip deploy/uptime-kuma statefulset/glitchtip-db --ignore-not-found >/dev/null 2>&1 || true
  [[ "$on" == *" without-clamav "* ]] && kubectl -n "$DATA" delete deploy/clamav svc/clamav --ignore-not-found >/dev/null
  return 0
}

# RabbitMQ creates its user only on its very first start (empty disk) and ignores the password afterwards. If
# K8S_RABBITMQ_PASSWORD changed since, the API is refused and live updates say "Broker not available". So on every
# deploy: make the user match .env (via rabbitmqctl inside the pod, which needs no password), give it rights on
# the "/" vhost, set the queue clean-up rule, and check the STOMP plugin is on.
# A StatefulSet never replaces a pod that is crash-looping: it waits for it to become healthy first, so a fix in the
# pod's settings would never be used. Delete such pods when their settings are out of date; they come back new.
replace_stuck_pods() {
  local ns=$1 sts pod rev cur ready
  for sts in $(kubectl -n "$ns" get statefulset -o jsonpath='{.items[*].metadata.name}'); do
    rev="$(kubectl -n "$ns" get statefulset "$sts" -o jsonpath='{.status.updateRevision}')"
    for pod in $(kubectl -n "$ns" get pods -l "app=$sts" -o jsonpath='{.items[*].metadata.name}'); do
      cur="$(kubectl -n "$ns" get pod "$pod" -o jsonpath='{.metadata.labels.controller-revision-hash}')"
      ready="$(kubectl -n "$ns" get pod "$pod" -o jsonpath='{.status.containerStatuses[0].ready}')"
      if [[ -n "$rev" && "$cur" != "$rev" && "$ready" != true ]]; then
        warn "$pod is not running and has old settings — replacing it"
        kubectl -n "$ns" delete pod "$pod" --wait=false >/dev/null
      fi
    done
  done
}

ensure_rabbitmq() {
  say "Checking the live-updates broker (RabbitMQ)"
  kubectl -n "$DATA" rollout status statefulset/rabbitmq --timeout=300s >/dev/null || { warn "RabbitMQ did not become ready: bash deploy/k8s/k8s.sh logs rabbitmq"; return 0; }
  local i
  for i in $(seq 1 30); do
    kubectl -n "$DATA" exec rabbitmq-0 -- rabbitmqctl -q await_startup >/dev/null 2>&1 && break
    sleep 5
  done
  local rmq=(kubectl -n "$DATA" exec -i rabbitmq-0 --)
  if ! "${rmq[@]}" rabbitmq-plugins -q is_enabled rabbitmq_stomp >/dev/null 2>&1; then
    warn "RabbitMQ's STOMP plugin is off — live updates can't work. Check: kubectl -n $DATA exec rabbitmq-0 -- rabbitmq-plugins list"
  fi
  # The password is passed on stdin (not on this machine's command line).
  local set_pw='read -r P; if rabbitmqctl -q list_users | grep -q "^smart-clinic[[:space:]]"; then rabbitmqctl -q change_password smart-clinic "$P"; else rabbitmqctl -q add_user smart-clinic "$P"; fi'
  printf '%s\n' "$(env_get K8S_RABBITMQ_PASSWORD)" | "${rmq[@]}" sh -c "$set_pw" >/dev/null || warn "Could not set the RabbitMQ password (see above)"
  "${rmq[@]}" rabbitmqctl -q set_user_tags smart-clinic administrator >/dev/null || warn "Could not set the RabbitMQ user tags"
  "${rmq[@]}" rabbitmqctl -q set_permissions -p / smart-clinic '.*' '.*' '.*' >/dev/null  || warn "Could not set the RabbitMQ rights"
  "${rmq[@]}" rabbitmqctl -q set_policy -p / --apply-to queues live-update-queues '.*-user' '{"expires":3600000,"message-ttl":60000}' >/dev/null || warn "Could not set the queue clean-up rule"
  if printf '%s\n' "$(env_get K8S_RABBITMQ_PASSWORD)" | "${rmq[@]}" sh -c 'read -r P; rabbitmqctl -q authenticate_user smart-clinic "$P"' >/dev/null 2>&1; then
    say "RabbitMQ ready: user, rights and STOMP checked"
  else
    warn "RabbitMQ refused the app's password even after resetting it — see: bash deploy/k8s/k8s.sh logs rabbitmq"
  fi
}

cmd_deploy() {
  need_env; need_cluster
  local m tag url members=1 comps
  m="$(mode)"; [[ "$m" == server ]] && members=3
  [[ "$m" == server && -z "$(env_get APP_DOMAIN)" ]] && die "Server mode needs APP_DOMAIN in .env (your domain, pointing at this server)."
  mkdir -p "$GEN"
  if [[ "${1:-}" == --no-build ]]; then
    [[ -f "$GEN/last-tag" ]] || die "No images built yet — run deploy without --no-build."
    tag="$(cat "$GEN/last-tag")"
  else
    tag="$(date -u +%Y%m%d%H%M%S)"; build_images "$tag"
  fi
  url="$(public_url)"
  if docker ps --filter label=com.docker.compose.service=ngrok -q 2>/dev/null | grep -q . && [[ "$url" == https://* && "$m" == wsl ]]; then
    warn "The Docker setup's ngrok is still running and holds https://$(env_get APP_DOMAIN). Stop Docker first: bash deploy/ngrok/tunnel.sh down"
  fi
  kubectl apply -f "$K8S/base/namespaces.yaml" >/dev/null
  write_secrets "$m" "$url" "$members"
  comps="$(write_kustomization "$m" "$tag")"
  [[ "$m" == server ]] && kubectl apply -f "$GEN/cluster-issuer.yaml" >/dev/null
  say "Applying (mode: $m${comps:+, extras: $(echo $comps | tr '\n' ' ')})"
  kubectl -n "$DATA" delete job mongo-init rabbitmq-policy --ignore-not-found >/dev/null   # one-off jobs run again
  kubectl apply -k "$GEN"
  # shellcheck disable=SC2086
  remove_unused $comps
  kubectl rollout restart -n "$APP" deploy/web >/dev/null 2>&1 || true   # picks up a changed cluster-info
  sleep 3; replace_stuck_pods "$DATA"
  say "Waiting for the database"
  kubectl -n "$DATA" rollout status statefulset/mongo --timeout=600s
  kubectl -n "$DATA" wait --for=condition=complete job/mongo-init --timeout=600s >/dev/null || { kubectl -n "$DATA" logs job/mongo-init --tail=30; die "Database setup did not finish (log above)."; }
  ensure_rabbitmq
  say "Waiting for the app (first start of the API takes 1-3 min)"
  kubectl -n "$APP" rollout status deploy/api --timeout=900s
  kubectl -n "$APP" rollout status deploy/web --timeout=300s
  say "Smart Clinic is running: $url"
  if [[ "$url" == https://* && "$m" == wsl ]]; then echo "  Also on this machine: http://localhost"; fi
}

cmd_start() {
  say "Starting the cluster"
  if docker ps --filter label=com.docker.compose.service=ngrok -q 2>/dev/null | grep -q .; then
    warn "The Docker setup's ngrok is running and holds your ngrok address. Stopping Docker first: bash deploy/ngrok/tunnel.sh down"
    bash deploy/ngrok/tunnel.sh down || true
  fi
  sudo systemctl start k3s; sleep 5; export KUBECONFIG="$HOME/.kube/config"
  kubectl wait --for=condition=Ready node --all --timeout=300s >/dev/null
  # Reconnect the tunnel now that the address is free (the old agent may have started before Docker let go of it).
  if kubectl -n "$APP" get deploy/ngrok >/dev/null 2>&1; then
    kubectl -n "$APP" rollout restart deploy/ngrok >/dev/null
    say "Reconnecting ngrok"
  fi
  say "Started. The app needs 1-3 minutes: bash deploy/k8s/k8s.sh status"
}

cmd_status() {
  need_cluster
  for ns in "$APP" "$DATA" "$AI"; do echo "── $ns"; kubectl -n "$ns" get pods -o wide 2>/dev/null || true; done
  echo "── storage"; kubectl get pvc -A 2>/dev/null | grep -E "NAMESPACE|smart-clinic" || true
}

cmd_logs() {
  need_cluster
  local what="${1:-api}" ns="$APP"
  case "$what" in mongo|valkey|rabbitmq|seaweedfs|clamav|backup) ns="$DATA";; whisper|ollama) ns="$AI";; esac
  # Follow live only when watched in a terminal; piped (| grep, | tail) it prints and ends.
  local follow=(); [[ -t 1 ]] && follow=(-f)
  kubectl -n "$ns" logs -l "app=$what" --prefix --tail=200 "${follow[@]}" --max-log-requests 10
}

cmd_migrate() {
  need_env; need_cluster
  local mongo_c api_c dir
  mongo_c="$(docker ps -q --filter label=com.docker.compose.project=smart-clinic-public --filter label=com.docker.compose.service=mongo | head -1)"
  [[ -n "$mongo_c" ]] || mongo_c="$(docker ps -q --filter label=com.docker.compose.service=mongo | head -1)"
  [[ -n "$mongo_c" ]] || die "The Docker setup isn't running. Start it (bash deploy/ngrok/tunnel.sh up), then run migrate again."
  api_c="$(docker ps -aq --filter "label=com.docker.compose.project=$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project"}}' "$mongo_c")" --filter label=com.docker.compose.service=api | head -1)"
  warn "This REPLACES the cluster's database with the one from Docker (the Docker copy is not changed)."
  read -rp "Type yes to continue: " a; [[ "$a" == yes ]] || die "Cancelled."
  dir="$(backup_root)/k8s-import"; rm -rf "$dir"; mkdir -p "$dir"
  say "Exporting the database from Docker"
  docker exec "$mongo_c" mongodump --quiet --uri "mongodb://localhost:27017/?directConnection=true" --db smart_clinic_db --archive --gzip > "$dir/db.archive.gz"
  if [[ -n "$api_c" ]]; then
    say "Copying uploaded files from Docker"
    docker cp "$api_c:/app/data/documents" "$dir/documents" 2>/dev/null || warn "No uploaded files found."
  fi
  say "Importing into the cluster"
  kubectl -n "$DATA" delete job import-from-docker --ignore-not-found >/dev/null
  cat <<EOF | kubectl apply -f - >/dev/null
apiVersion: batch/v1
kind: Job
metadata: { name: import-from-docker, namespace: $DATA }
spec:
  backoffLimit: 0
  ttlSecondsAfterFinished: 3600
  template:
    spec:
      restartPolicy: Never
      securityContext: { runAsUser: $(id -u), runAsGroup: $(id -g) }
      initContainers:
        - name: database
          image: mongo:7.0
          env:
            - { name: HOME, value: /tmp }
            - name: ROOT_PASSWORD
              valueFrom: { secretKeyRef: { name: mongo, key: root-password } }
          command: ["sh", "-c", "mongorestore --quiet --uri \"mongodb://root:\${ROOT_PASSWORD}@mongo-0.mongo.$DATA.svc.cluster.local:27017/?authSource=admin&directConnection=true\" --nsInclude 'smart_clinic_db.*' --drop --archive=/import/db.archive.gz --gzip && echo 'database imported'"]
          volumeMounts: [{ name: import, mountPath: /import, readOnly: true }]
      containers:
        - name: documents
          image: amazon/aws-cli:2.22.35
          env:
            - { name: HOME, value: /tmp }
            - { name: AWS_DEFAULT_REGION, value: us-east-1 }
            - name: AWS_ACCESS_KEY_ID
              valueFrom: { secretKeyRef: { name: seaweedfs, key: access-key } }
            - name: AWS_SECRET_ACCESS_KEY
              valueFrom: { secretKeyRef: { name: seaweedfs, key: secret-key } }
          command: ["sh", "-c", "E=--endpoint-url=http://seaweedfs.$DATA.svc.cluster.local:8333; if [ -d /import/documents ]; then aws s3 mb \$E s3://smart-clinic-documents 2>/dev/null; aws s3 sync --only-show-errors \$E /import/documents s3://smart-clinic-documents && echo 'documents imported'; else echo 'no documents to import'; fi"]
          volumeMounts: [{ name: import, mountPath: /import, readOnly: true }]
      volumes:
        - name: import
          hostPath: { path: "$dir", type: Directory }
EOF
  kubectl -n "$DATA" wait --for=condition=complete job/import-from-docker --timeout=1800s >/dev/null || true
  kubectl -n "$DATA" logs job/import-from-docker --all-containers --tail=20 || true
  kubectl -n "$APP" rollout restart deploy/api >/dev/null
  say "Done. The Docker setup can be stopped now: bash deploy/ngrok/tunnel.sh down"
}

cmd_backup() {
  need_cluster
  local job; job="backup-now-$(date +%s)"
  kubectl -n "$DATA" create job "$job" --from=cronjob/backup >/dev/null
  say "Backing up into $(backup_root)/k8s …"
  kubectl -n "$DATA" wait --for=condition=complete "job/$job" --timeout=1800s >/dev/null || true
  kubectl -n "$DATA" logs "job/$job" --all-containers --tail=20 || true
}

cmd_restore_test() {
  need_cluster
  local job; job="restore-test-now-$(date +%s)"
  kubectl -n "$DATA" create job "$job" --from=cronjob/restore-test >/dev/null
  say "Restoring the newest backup into a throw-away database …"
  kubectl -n "$DATA" wait --for=condition=complete "job/$job" --timeout=1800s >/dev/null || warn "The restore test failed."
  kubectl -n "$DATA" logs "job/$job" --tail=20 || true
}

cmd_domains() { # clinics' own web addresses (Settings → Website), once verified there, get a route here (+ HTTPS on a server)
  need_cluster
  local hosts h out="$GEN/clinic-domains.yaml"
  # shellcheck disable=SC2016  # the password expands inside the pod
  hosts="$(kubectl -n "$DATA" exec mongo-0 -c mongo -- sh -c 'mongosh --quiet "mongodb://root:$MONGO_INITDB_ROOT_PASSWORD@localhost:27017/smart_clinic_db?authSource=admin&directConnection=true" --eval "db.clinic_websites.find({domainVerified:true, customDomain:{\$type:\"string\"}},{customDomain:1}).forEach(d=>print(d.customDomain))"' 2>/dev/null \
    | tr '[:upper:]' '[:lower:]' | grep -E '^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$' | sort -u || true)"
  if [[ -z "$hosts" ]]; then
    kubectl -n "$APP" delete ingress clinic-domains --ignore-not-found >/dev/null
    say "No verified clinic domains yet (a clinic adds and verifies one in Settings → Website)."; return
  fi
  mkdir -p "$GEN"
  {
    echo "apiVersion: networking.k8s.io/v1"; echo "kind: Ingress"
    echo "metadata:"; echo "  name: clinic-domains"; echo "  namespace: $APP"
    [[ "$(mode)" == server ]] && { echo "  annotations:"; echo "    cert-manager.io/cluster-issuer: letsencrypt"; }
    echo "spec:"; echo "  ingressClassName: traefik"
    if [[ "$(mode)" == server ]]; then
      echo "  tls:"; while read -r h; do echo "    - { hosts: [ \"$h\" ], secretName: \"site-${h//./-}-tls\" }"; done <<< "$hosts"
    fi
    echo "  rules:"
    while read -r h; do
      echo "    - host: \"$h\""; echo "      http:"; echo "        paths:"
      echo "          - { path: /, pathType: Prefix, backend: { service: { name: web, port: { number: 80 } } } }"
    done <<< "$hosts"
  } > "$out"
  kubectl apply -f "$out" >/dev/null
  say "Routes ready for: $(echo "$hosts" | paste -sd' ')"
  [[ "$(mode)" == server ]] || warn "On this test machine there is no HTTPS for these names. Use K8S_MODE=server on a real server."
  echo "  Each domain's DNS must point at this server (A record, or CNAME to $(env_get APP_DOMAIN))."
}

cmd_argocd() {
  need_cluster
  say "Installing Argo CD ($ARGOCD_VERSION, Apache 2.0)"
  kubectl create namespace argocd --dry-run=client -o yaml | kubectl apply -f - >/dev/null
  kubectl apply -n argocd --server-side --force-conflicts -f "https://raw.githubusercontent.com/argoproj/argo-cd/$ARGOCD_VERSION/manifests/install.yaml" >/dev/null
  kubectl -n argocd rollout status deploy/argocd-server --timeout=600s
  say "Argo CD is running. Open it:  kubectl -n argocd port-forward svc/argocd-server 8443:443   → https://localhost:8443"
  echo "  User: admin. Password (shown once, change it after signing in):"
  echo "    kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d; echo"
  echo "  To deploy from Git, see deploy/k8s/argocd/application.yaml"
}

case "${1:-help}" in
  install)   cmd_install ;;
  deploy)    shift; cmd_deploy "${1:-}" ;;
  status)    cmd_status ;;
  url)       need_env; public_url ;;
  logs)      shift; cmd_logs "${1:-api}" ;;
  mail)      need_cluster; say "Email viewer: http://localhost:8025  (Ctrl+C to close)"; kubectl -n "$APP" port-forward svc/mailpit 8025:8025 ;;
  scale)     need_cluster; [[ "${2:-}" =~ ^[1-9][0-9]*$ ]] || die "Usage: k8s.sh scale <number of API copies>"; kubectl -n "$APP" scale deploy/api --replicas="$2" ;;
  migrate)   cmd_migrate ;;
  backup)    cmd_backup ;;
  restore-test) cmd_restore_test ;;
  errors)    need_cluster; say "GlitchTip: http://localhost:8000  (Ctrl+C to close)"; kubectl -n smart-clinic-ops port-forward svc/glitchtip 8000:8000 ;;
  status-page) need_cluster; say "Uptime Kuma: http://localhost:3001  (Ctrl+C to close)"; kubectl -n smart-clinic-ops port-forward svc/uptime-kuma 3001:3001 ;;
  stop)      say "Stopping the cluster (data is kept)"; sudo systemctl stop k3s; sudo /usr/local/bin/k3s-killall.sh >/dev/null 2>&1 || true ;;
  start)     cmd_start ;;
  domains)   cmd_domains ;;
  realtime)  need_env; need_cluster; ensure_rabbitmq; say "The API reconnects by itself within a few seconds — reload the page." ;;
  argocd)    cmd_argocd ;;
  uninstall)
    warn "This removes K3s and EVERYTHING stored in the cluster (database, files). Backups in $(backup_root)/k8s are kept."
    read -rp "Type delete everything to continue: " a; [[ "$a" == "delete everything" ]] || die "Cancelled."
    sudo /usr/local/bin/k3s-uninstall.sh ;;
  *) awk 'NR == 1 { next } /^#/ { sub(/^# ?/, ""); print; next } { exit }' "$0" ;;
esac
