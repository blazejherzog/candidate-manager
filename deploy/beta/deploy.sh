#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$script_dir/remote-settings.sh"

backend_dir="$(cd "$script_dir/../.." && pwd)"
frontend_dir="$(cd "${BETA_FRONTEND_DIR:-$backend_dir/../candidate-manager-web}" && pwd)"
readiness_timeout_seconds="${BETA_READINESS_TIMEOUT_SECONDS:-900}"

for required_file in Dockerfile .dockerignore; do
  git -C "$frontend_dir" ls-files --error-unmatch "$required_file" >/dev/null 2>&1 || {
    echo "The frontend $required_file is not tracked by git in $frontend_dir: only tracked files are deployed." >&2
    exit 1
  }
done

run_remote "test -f '$BETA_REMOTE_ENV_FILE'" || {
  echo "Missing $BETA_REMOTE_ENV_FILE on $BETA_SSH_HOST: create it from deploy/beta/beta.env.example (docs/beta.md)." >&2
  exit 1
}
run_remote "mkdir -p '$BETA_REMOTE_DIR/candidate-manager' '$BETA_REMOTE_DIR/candidate-manager-web'"

staging_dir="$(mktemp -d)"
trap 'rm -rf "$staging_dir"' EXIT

stage_tracked_files() {
  (cd "$1" && git ls-files -z | while IFS= read -r -d '' path; do
    if [[ -e "$path" || -L "$path" ]]; then
      printf '%s\0' "$path"
    fi
  done | tar --null -T - -cf -) | tar -xf - -C "$2"
}

sync_repository() {
  local staged_dir="$staging_dir/$(basename "$2")"
  mkdir -p "$staged_dir"
  stage_tracked_files "$1" "$staged_dir"
  if [[ -z "$(ls -A "$staged_dir")" ]]; then
    echo "No tracked files in $1: nothing deployed." >&2
    exit 1
  fi
  rsync -az --delete -e "$rsync_remote_shell" "$staged_dir/" "$remote:$2/"
}
sync_repository "$backend_dir" "$BETA_REMOTE_DIR/candidate-manager"
sync_repository "$frontend_dir" "$BETA_REMOTE_DIR/candidate-manager-web"

if [[ "${BETA_SEQUENTIAL_BUILD:-0}" == 1 ]]; then
  run_remote "$remote_compose build app && $remote_compose build caddy"
fi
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

run_remote "docker image prune -f && docker builder prune -f --filter until=168h"
