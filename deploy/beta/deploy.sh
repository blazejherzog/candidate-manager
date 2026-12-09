#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$script_dir/remote-settings.sh"

backend_dir="$(cd "$script_dir/../.." && pwd)"
frontend_dir="$(cd "${BETA_FRONTEND_DIR:-$backend_dir/../candidate-manager-web}" && pwd)"
readiness_timeout_seconds="${BETA_READINESS_TIMEOUT_SECONDS:-900}"

run_remote "test -f '$BETA_REMOTE_ENV_FILE'" || {
  echo "Missing $BETA_REMOTE_ENV_FILE on $BETA_SSH_HOST: create it from deploy/beta/beta.env.example (docs/beta.md)." >&2
  exit 1
}
run_remote "mkdir -p '$BETA_REMOTE_DIR/candidate-manager' '$BETA_REMOTE_DIR/candidate-manager-web'"

sync_repository() {
  rsync -az --delete -e "ssh ${ssh_options[*]}" \
    --exclude target --exclude node_modules --exclude .git --exclude dist \
    --exclude .idea --exclude .claude --exclude '*.local' \
    "$1/" "$remote:$2/"
}
sync_repository "$backend_dir" "$BETA_REMOTE_DIR/candidate-manager"
sync_repository "$frontend_dir" "$BETA_REMOTE_DIR/candidate-manager-web"

run_remote "$remote_compose up -d --build --remove-orphans"

app_host="$(run_remote "sed -n 's/^APP_HOST=//p' '$BETA_REMOTE_ENV_FILE'" | tr -d "\"'")"
readiness_url="https://$app_host/actuator/health/readiness"
echo "Waiting for $readiness_url"
deadline=$((SECONDS + readiness_timeout_seconds))
until curl --fail --silent --output /dev/null --max-time 10 "$readiness_url"; do
  if (( SECONDS >= deadline )); then
    echo "Not ready after ${readiness_timeout_seconds}s. Check: ssh $remote \"$remote_compose ps\"" >&2
    exit 1
  fi
  sleep 10
done
echo "Ready: https://$app_host"
