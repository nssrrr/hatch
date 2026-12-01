#!/usr/bin/env bash
# One-time setup for the Hatch staging server (Debian 13). Run as root, from the project root on your machine:
#   scp infra/server/setup.sh root@62.83.135.66:/root/hatch-setup.sh
#   ssh root@62.83.135.66 "bash /root/hatch-setup.sh"
# Safe to run again: every step installs idempotently or overwrites its own config.
set -euo pipefail

DEPLOY_USER=claude

echo "==> Docker Engine and Compose, from Docker's own apt repository"
apt-get update
apt-get install -y ca-certificates curl
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
. /etc/os-release
cat > /etc/apt/sources.list.d/docker.sources <<EOF
Types: deb
URIs: https://download.docker.com/linux/debian
Suites: ${VERSION_CODENAME}
Components: stable
Signed-By: /etc/apt/keyrings/docker.asc
EOF
apt-get update
apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
systemctl enable --now docker

echo "==> Let ${DEPLOY_USER} use Docker (note: the docker group is root-equivalent on this machine)"
usermod -aG docker "${DEPLOY_USER}"

echo "==> Automatic security updates"
echo "unattended-upgrades unattended-upgrades/enable_auto_updates boolean true" | debconf-set-selections
DEBIAN_FRONTEND=noninteractive apt-get install -y unattended-upgrades
dpkg-reconfigure -f noninteractive unattended-upgrades

echo "==> Firewall: SSH, HTTP and HTTPS in, everything else dropped"
# Only touches its own table. Debian's default config starts with "flush ruleset", which would also wipe Docker's rules.
apt-get install -y nftables
cat > /etc/nftables.conf <<'EOF'
#!/usr/sbin/nft -f
table inet host_firewall
delete table inet host_firewall

table inet host_firewall {
    chain input {
        type filter hook input priority filter; policy drop;
        ct state established,related accept
        ct state invalid drop
        iif "lo" accept
        meta l4proto { icmp, ipv6-icmp } accept
        tcp dport { 22, 80, 443 } accept
    }
}
EOF
systemctl enable nftables
nft -f /etc/nftables.conf

echo "==> Done"
docker --version
docker compose version
nft list table inet host_firewall
