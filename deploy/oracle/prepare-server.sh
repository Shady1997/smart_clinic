#!/usr/bin/env bash
# One-time setup of a fresh Ubuntu 22.04/24.04 server (Oracle Cloud Always Free Ampere A1, or any VPS).
# Installs Docker + Compose, opens ports 80/443 in the OS firewall, adds swap, enables unattended security updates.
# Run as the default user (ubuntu):   bash deploy/oracle/prepare-server.sh
set -euo pipefail
[[ $EUID -eq 0 ]] && SUDO="" || SUDO="sudo"

echo "[1/5] Updating packages…"
$SUDO apt-get update -y
$SUDO DEBIAN_FRONTEND=noninteractive apt-get upgrade -y
$SUDO DEBIAN_FRONTEND=noninteractive apt-get install -y ca-certificates curl git unzip openssl iptables-persistent unattended-upgrades

echo "[2/5] Installing Docker Engine + Compose plugin…"
if ! command -v docker >/dev/null; then
  curl -fsSL https://get.docker.com | $SUDO sh
fi
$SUDO systemctl enable --now docker
$SUDO usermod -aG docker "${SUDO_USER:-$USER}" || true

echo "[3/5] Opening ports 80 and 443 in the OS firewall…"
# Oracle's Ubuntu images ship iptables rules that REJECT everything except SSH. Insert ACCEPT rules before that REJECT.
for port in 80 443; do
  $SUDO iptables -C INPUT -p tcp --dport "$port" -m state --state NEW -j ACCEPT 2>/dev/null \
    || $SUDO iptables -I INPUT 5 -p tcp --dport "$port" -m state --state NEW -j ACCEPT
done
$SUDO iptables -C INPUT -p udp --dport 443 -j ACCEPT 2>/dev/null || $SUDO iptables -I INPUT 5 -p udp --dport 443 -j ACCEPT
$SUDO netfilter-persistent save

echo "[4/5] Adding 4 GB swap (protects against memory spikes during the first build)…"
if ! swapon --show | grep -q /swapfile; then
  $SUDO fallocate -l 4G /swapfile && $SUDO chmod 600 /swapfile && $SUDO mkswap /swapfile && $SUDO swapon /swapfile
  grep -q /swapfile /etc/fstab || echo '/swapfile none swap sw 0 0' | $SUDO tee -a /etc/fstab >/dev/null
fi

echo "[5/5] Enabling automatic security updates…"
$SUDO dpkg-reconfigure -f noninteractive unattended-upgrades

echo
echo "Done. Log out and back in (so 'docker' works without sudo), then run:  bash deploy/oracle/make-env.sh"
docker --version || true
