#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$script_dir/remote-settings.sh"

local_backup_dir="${BETA_LOCAL_BACKUP_DIR:-$HOME/candidate-manager-beta-backups}"
remote_backup_dir="beta-backups"
timestamp="$(date -u +%Y%m%dT%H%M%SZ)"

run_remote "mkdir -p '$remote_backup_dir' && chmod 700 '$remote_backup_dir'"
for database in candidate_manager keycloak; do
  remote_file="$remote_backup_dir/$timestamp-$database.dump"
  run_remote "$remote_compose exec -T postgres pg_dump --username postgres --format custom $database > '$remote_file'"
done

mkdir -p "$local_backup_dir"
chmod 700 "$local_backup_dir"
rsync -az -e "ssh ${ssh_options[*]}" "$remote:$remote_backup_dir/$timestamp-*.dump" "$local_backup_dir/"
echo "Backups in $local_backup_dir:"
ls -1 "$local_backup_dir" | grep "^$timestamp-"
