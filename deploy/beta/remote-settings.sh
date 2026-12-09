: "${BETA_SSH_HOST:?set BETA_SSH_HOST to the server address}"
BETA_SSH_USER="${BETA_SSH_USER:-ubuntu}"
BETA_REMOTE_DIR="${BETA_REMOTE_DIR:-candidate-manager-beta}"
BETA_REMOTE_ENV_FILE="${BETA_REMOTE_ENV_FILE:-beta.env}"
ssh_options=(-o ServerAliveInterval=30)
if [[ -n "${BETA_SSH_KEY:-}" ]]; then
  if [[ "$BETA_SSH_KEY" == *"'"* ]]; then
    echo "BETA_SSH_KEY must not contain a single quote." >&2
    exit 1
  fi
  ssh_options+=(-i "$BETA_SSH_KEY")
fi
remote="${BETA_SSH_USER}@${BETA_SSH_HOST}"
remote_compose="docker compose -f '${BETA_REMOTE_DIR}/candidate-manager/deploy/beta/compose.yaml' --env-file '${BETA_REMOTE_ENV_FILE}'"
rsync_remote_shell="ssh$(printf " '%s'" "${ssh_options[@]}")"

run_remote() {
  ssh "${ssh_options[@]}" "$remote" "$@"
}
