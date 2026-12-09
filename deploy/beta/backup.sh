#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$script_dir/remote-settings.sh"

local_backup_dir="${BETA_LOCAL_BACKUP_DIR:-$HOME/candidate-manager-beta-backups}"
remote_backup_dir="beta-backups"
timestamp="$(date -u +%Y%m%dT%H%M%SZ)"
remote_log="$remote_backup_dir/$timestamp.log"

read -r -d '' dump_with_services_stopped <<'REMOTE' || true
set -euo pipefail
trap '' HUP PIPE
compose=(docker compose -f "$1" --env-file "$2")
backup_dir="$3"
timestamp="$4"
exec >>"$backup_dir/$timestamp.log" 2>&1
running=($("${compose[@]}" ps --status running --services | grep -xE 'app|keycloak' || true))
start_previously_running() {
  if (( ${#running[@]} )); then
    "${compose[@]}" start "${running[@]}"
  fi
}
trap start_previously_running EXIT
if (( ${#running[@]} )); then
  "${compose[@]}" stop "${running[@]}"
fi
for database in candidate_manager keycloak; do
  file="$backup_dir/$timestamp-$database.dump"
  if ! "${compose[@]}" exec -T postgres pg_dump --username postgres --format custom "$database" > "$file.partial"; then
    rm -f "$file.partial"
    exit 1
  fi
  mv "$file.partial" "$file"
done
REMOTE

run_remote "mkdir -p '$remote_backup_dir' && chmod 700 '$remote_backup_dir'"
dump_status=0
run_remote "bash -c $(printf '%q' "$dump_with_services_stopped") backup $(printf '%q ' \
  "$BETA_REMOTE_DIR/candidate-manager/deploy/beta/compose.yaml" "$BETA_REMOTE_ENV_FILE" "$remote_backup_dir" "$timestamp")" \
  || dump_status=$?
run_remote "cat '$remote_log'"
if (( dump_status != 0 )); then
  echo "Backup failed (exit $dump_status); the services that were running have been started again." >&2
  exit "$dump_status"
fi

mkdir -p "$local_backup_dir"
chmod 700 "$local_backup_dir"
rsync -az -e "$rsync_remote_shell" "$remote:$remote_backup_dir/$timestamp-*.dump" "$local_backup_dir/"
echo "Backups in $local_backup_dir:"
ls -1 "$local_backup_dir" | grep "^$timestamp-"
