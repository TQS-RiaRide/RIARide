#!/usr/bin/env bash
# One-time setup of the university VM for the deploy workflow (ADR 0011, infra/deploy/README.md).
# Run over SSH (eduroam or VPN) by a team member with sudo, on Ubuntu or Debian:
#   sudo infra/deploy/bootstrap-vm.sh <vm-hostname>
# It asks for a runner registration token (GitHub: organization Settings > Actions > Runners >
# New runner); the token is read from the terminal and never written to disk by this script.
#
# What it sets up:
# - Docker Engine with the Compose plugin, in rootless mode for the user riaride-deploy, so the
#   runner is not root-equivalent; the system-wide (root) daemon is disabled;
# - unprivileged ports from 443, so the rootless edge proxies can listen on 443 and 8443;
# - /srv/riaride/{staging,production}/tls with a self-signed certificate, readable by the proxy's
#   nginx user through the group (the secrets are not
#   on the VM: they are GitHub environment secrets, passed to each deploy job);
# - the GitHub Actions runner, as a service running as riaride-deploy, in the runner group
#   RUNNER_GROUP (default riaride-deploy; see infra/deploy/README.md) with the label riaride-deploy.
# Idempotent: steps already done are skipped.
set -euo pipefail

VM_HOSTNAME="${1:?usage: sudo bootstrap-vm.sh <vm-hostname>}"
DEPLOY_USER=riaride-deploy
RIARIDE_ROOT=/srv/riaride
GITHUB_ORG_URL=https://github.com/TQS-RiaRide
RUNNER_GROUP="${RUNNER_GROUP:-riaride-deploy}"
RUNNER_LABEL=riaride-deploy
RUNNER_VERSION=2.338.2
RUNNER_SHA256=baebf204307bac6193480852732f0aba2ae97b6c5597c244f4d5558390147c40
CERT_DAYS=400
SWAP_FILE=/swapfile-riaride
SWAP_SIZE=4G

if [[ $EUID -ne 0 ]]; then
  echo "Run with sudo." >&2
  exit 1
fi

step() { printf '\n==> %s\n' "$*"; }

as_deploy_user() {
  local uid
  uid="$(id -u "$DEPLOY_USER")"
  sudo -u "$DEPLOY_USER" -H env XDG_RUNTIME_DIR="/run/user/$uid" \
    DBUS_SESSION_BUS_ADDRESS="unix:path=/run/user/$uid/bus" "$@"
}

step "Docker Engine and tools"
if ! command -v dockerd-rootless-setuptool.sh >/dev/null; then
  # shellcheck source=/dev/null
  . /etc/os-release
  apt-get update -q
  apt-get install -y -q ca-certificates curl gnupg openssl uidmap dbus-user-session git
  install -m 0755 -d /etc/apt/keyrings
  curl --proto '=https' --tlsv1.2 -fsSL "https://download.docker.com/linux/$ID/gpg" -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/$ID $VERSION_CODENAME stable" \
    >/etc/apt/sources.list.d/docker.list
  apt-get update -q
  apt-get install -y -q docker-ce docker-ce-cli containerd.io docker-compose-plugin docker-ce-rootless-extras
fi
# Only the rootless daemon runs, so no one gets root through the docker group.
systemctl disable --now docker.service docker.socket >/dev/null 2>&1 || true

# Ubuntu 24.04 restricts unprivileged user namespaces through AppArmor, which rootless Docker
# needs: allow them for rootlesskit only (Docker's documented profile).
if [[ "$(cat /proc/sys/kernel/apparmor_restrict_unprivileged_userns 2>/dev/null)" == 1 ]] &&
  ! grep -rqs '/usr/bin/rootlesskit' /etc/apparmor.d/; then
  step "AppArmor profile for rootlesskit"
  cat >/etc/apparmor.d/usr.bin.rootlesskit <<'PROFILE'
abi <abi/4.0>,
include <tunables/global>

/usr/bin/rootlesskit flags=(unconfined) {
  userns,

  include if exists <local/usr.bin.rootlesskit>
}
PROFILE
  systemctl restart apparmor.service
fi

step "Swap ($SWAP_SIZE in $SWAP_FILE)"
# Two stacks are tight in 3.7 GB of memory: swap absorbs peaks such as both JVMs starting.
if [[ ! -f "$SWAP_FILE" ]]; then
  fallocate -l "$SWAP_SIZE" "$SWAP_FILE"
  chmod 600 "$SWAP_FILE"
  mkswap "$SWAP_FILE" >/dev/null
  echo "$SWAP_FILE none swap sw 0 0" >>/etc/fstab
fi
swapon --show=NAME | grep -qx "$SWAP_FILE" || swapon "$SWAP_FILE"

step "Unprivileged ports from 443"
echo "net.ipv4.ip_unprivileged_port_start=443" >/etc/sysctl.d/99-riaride.conf
sysctl -q --system

step "User $DEPLOY_USER with rootless Docker"
if ! id "$DEPLOY_USER" >/dev/null 2>&1; then
  useradd --create-home --shell /bin/bash "$DEPLOY_USER"
fi
loginctl enable-linger "$DEPLOY_USER"
deploy_uid="$(id -u "$DEPLOY_USER")"
for _ in $(seq 1 10); do
  [[ -d "/run/user/$deploy_uid" ]] && break
  sleep 1
done
if ! as_deploy_user systemctl --user is-active --quiet docker; then
  as_deploy_user dockerd-rootless-setuptool.sh install
fi
as_deploy_user systemctl --user enable --now docker
DOCKER_HOST="unix:///run/user/$deploy_uid/docker.sock"

step "Environment directories and self-signed certificates"
# Rootless Docker maps container gid N (N >= 1) to the host gid SUBGID_START + N - 1, taken from the
# deploy user's range in /etc/subgid. The nginx group of the proxy image is gid 101.
NGINX_CONTAINER_GID=101
subgid_start="$(awk -F: -v u="$DEPLOY_USER" '$1 == u { print $2; exit }' /etc/subgid)"
if [[ -z "$subgid_start" ]]; then
  echo "No subordinate gid range for $DEPLOY_USER in /etc/subgid." >&2
  exit 1
fi
NGINX_GID=$((subgid_start + NGINX_CONTAINER_GID - 1))
for env in staging production; do
  dir="$RIARIDE_ROOT/$env"
  install -d -m 700 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$dir" "$dir/tls"
  if [[ ! -f "$dir/tls/cert.pem" ]]; then
    openssl req -x509 -newkey rsa:3072 -nodes -days "$CERT_DAYS" \
      -keyout "$dir/tls/key.pem" -out "$dir/tls/cert.pem" \
      -subj "/CN=$VM_HOSTNAME" -addext "subjectAltName=DNS:$VM_HOSTNAME" 2>/dev/null
    chown "$DEPLOY_USER:$DEPLOY_USER" "$dir/tls/key.pem" "$dir/tls/cert.pem"
    chmod 600 "$dir/tls/key.pem"
    echo "Created a self-signed certificate for $VM_HOSTNAME in $dir/tls"
  fi
  # The edge proxy runs as the nginx user (uid/gid 101 in the image). Under rootless Docker that
  # gid is the host gid NGINX_GID (see above), so the group, not the owner, must read the key. Done
  # on every run, so keys created by earlier runs are fixed too.
  chgrp "$NGINX_GID" "$dir/tls" "$dir/tls/key.pem" "$dir/tls/cert.pem"
  chmod 750 "$dir/tls"
  chmod 640 "$dir/tls/key.pem"
done
# Shared Prometheus file_sd target directory (RIA-175): written by deploy.sh and removed by
# release.yml's stop-staging job and clean.yml as the deploy user. Mode 755 so prom/prometheus
# (uid 65534, mapped to a subuid / "other" under rootless Docker) can read the target files.
install -d -m 755 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$RIARIDE_ROOT/monitoring" "$RIARIDE_ROOT/monitoring/targets"

step "GitHub Actions runner"
runner_dir="/home/$DEPLOY_USER/actions-runner"
if [[ ! -f "$runner_dir/.runner" ]]; then
  archive="actions-runner-linux-x64-$RUNNER_VERSION.tar.gz"
  sudo -u "$DEPLOY_USER" mkdir -p "$runner_dir"
  sudo -u "$DEPLOY_USER" curl --proto '=https' --tlsv1.2 -fsSL -o "$runner_dir/$archive" \
    "https://github.com/actions/runner/releases/download/v$RUNNER_VERSION/$archive"
  echo "$RUNNER_SHA256  $runner_dir/$archive" | sha256sum -c -
  sudo -u "$DEPLOY_USER" tar -xzf "$runner_dir/$archive" -C "$runner_dir"
  rm "$runner_dir/$archive"
  read -rsp "Runner registration token: " ACTIONS_RUNNER_INPUT_TOKEN
  echo
  # config.sh reads --token from ACTIONS_RUNNER_INPUT_TOKEN, so the token never appears in a
  # process's arguments (visible with ps).
  export ACTIONS_RUNNER_INPUT_TOKEN
  (cd "$runner_dir" && sudo -u "$DEPLOY_USER" --preserve-env=ACTIONS_RUNNER_INPUT_TOKEN \
    ./config.sh --unattended --url "$GITHUB_ORG_URL" --runnergroup "$RUNNER_GROUP" \
    --labels "$RUNNER_LABEL" --name "riaride-vm" --replace)
  unset ACTIONS_RUNNER_INPUT_TOKEN
fi
# The runner's jobs talk to the rootless daemon of riaride-deploy.
if ! grep -q '^DOCKER_HOST=' "$runner_dir/.env" 2>/dev/null; then
  echo "DOCKER_HOST=$DOCKER_HOST" | sudo -u "$DEPLOY_USER" tee -a "$runner_dir/.env" >/dev/null
fi
if [[ ! -f "$runner_dir/.service" ]]; then
  (cd "$runner_dir" && ./svc.sh install "$DEPLOY_USER")
fi
(cd "$runner_dir" && ./svc.sh start)

step "Checks"
free -h | awk 'NR==2 {print "Memory: " $2 " (two stacks need about 8 GB)"}'
for host in github.com api.github.com ghcr.io pkg-containers.githubusercontent.com; do
  # Any HTTP answer proves the connection; some hosts answer 400 on /, so no -f.
  if curl -sS -o /dev/null --max-time 10 "https://$host"; then
    echo "Outbound HTTPS to $host: ok"
  else
    echo "Outbound HTTPS to $host: FAILED (the runner and image pulls need it)" >&2
  fi
done

cat <<EOF

Done. Next (infra/deploy/README.md):
  1. Create the GitHub environments staging and production, with their secrets and variables:
       staging:    PUBLIC_URL=https://$VM_HOSTNAME:8443  HTTPS_PORT=8443
       production: PUBLIC_URL=https://$VM_HOSTNAME       HTTPS_PORT=443
  2. Check the other GitHub settings (runner group, approvals).
  3. Merge to main, or run the Publish workflow on main.
EOF
