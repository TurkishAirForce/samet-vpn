#!/usr/bin/env bash
# SametVPN sunucu kurulumu (Ubuntu/Debian). Kullanım:
#   curl -fsSL https://raw.githubusercontent.com/TurkishAirForce/samet-vpn/main/server/kurulum.sh | sudo bash
# İsteğe bağlı: SNI=www.example.com PORT=443 ile çağır.
set -euo pipefail

SNI="${SNI:-www.microsoft.com}"
PORT="${PORT:-443}"
CONF=/usr/local/etc/xray/config.json
SAVE=/root/sametvpn

[ "$(id -u)" = 0 ] || { echo "sudo ile çalıştır"; exit 1; }

export DEBIAN_FRONTEND=noninteractive
apt-get update -y
apt-get install -y curl openssl qrencode unattended-upgrades iptables-persistent

# Xray çekirdeği (resmi kurulum betiği)
bash -c "$(curl -fsSL https://github.com/XTLS/Xray-install/raw/main/install-release.sh)" @ install

mkdir -p "$SAVE"
if [ -f "$SAVE/env" ]; then
  . "$SAVE/env"   # tekrar çalıştırmada aynı anahtarlar korunur
else
  UUID=$(xray uuid)
  KEYS=$(xray x25519)
  PRIV=$(echo "$KEYS" | grep -i '^private' | awk '{print $NF}')
  PUB=$(echo "$KEYS" | grep -iE '^(public|password)' | head -1 | awk '{print $NF}')
  SID=$(openssl rand -hex 8)
  printf 'UUID=%s\nPRIV=%s\nPUB=%s\nSID=%s\n' "$UUID" "$PRIV" "$PUB" "$SID" > "$SAVE/env"
  chmod 600 "$SAVE/env"
fi

cat > "$CONF" <<EOF
{
  "log": { "loglevel": "warning" },
  "inbounds": [{
    "listen": "0.0.0.0",
    "port": $PORT,
    "protocol": "vless",
    "settings": {
      "clients": [{ "id": "$UUID", "flow": "xtls-rprx-vision" }],
      "decryption": "none"
    },
    "streamSettings": {
      "network": "tcp",
      "security": "reality",
      "realitySettings": {
        "dest": "$SNI:443",
        "serverNames": ["$SNI"],
        "privateKey": "$PRIV",
        "shortIds": ["$SID"]
      }
    },
    "sniffing": { "enabled": true, "destOverride": ["http", "tls", "quic"], "routeOnly": true }
  }],
  "outbounds": [
    { "protocol": "freedom", "tag": "direct" },
    { "protocol": "blackhole", "tag": "block" }
  ],
  "routing": {
    "rules": [{ "type": "field", "protocol": ["bittorrent"], "outboundTag": "block" }]
  }
}
EOF

xray run -test -config "$CONF"
systemctl enable xray >/dev/null 2>&1
systemctl restart xray

# Güvenlik duvarı (Oracle Cloud imajları varsayılan olarak portları kapatır)
iptables -C INPUT -p tcp --dport "$PORT" -j ACCEPT 2>/dev/null || iptables -I INPUT -p tcp --dport "$PORT" -j ACCEPT
netfilter-persistent save >/dev/null 2>&1 || true
if command -v ufw >/dev/null && ufw status | grep -q active; then ufw allow "$PORT"/tcp; fi

# Hız: BBR
grep -q bbr /etc/sysctl.conf || printf 'net.core.default_qdisc=fq\nnet.ipv4.tcp_congestion_control=bbr\n' >> /etc/sysctl.conf
sysctl -p >/dev/null 2>&1 || true

# Otomatik güncellemeler: sistem + haftalık Xray çekirdeği
dpkg-reconfigure -f noninteractive unattended-upgrades >/dev/null 2>&1 || true
cat > /etc/cron.weekly/xray-update <<'EOF'
#!/bin/sh
bash -c "$(curl -fsSL https://github.com/XTLS/Xray-install/raw/main/install-release.sh)" @ install >/dev/null 2>&1 && systemctl restart xray
EOF
chmod +x /etc/cron.weekly/xray-update

IP=$(curl -fsS4 https://api.ipify.org || hostname -I | awk '{print $1}')
LINK="vless://$UUID@$IP:$PORT?encryption=none&flow=xtls-rprx-vision&security=reality&sni=$SNI&fp=chrome&pbk=$PUB&sid=$SID&type=tcp#SametVPN"
echo "$LINK" > "$SAVE/link.txt"

echo
echo "==================== HAZIR ===================="
echo "Bu QR kodu SametVPN uygulamasında 'QR tara' ile okut:"
qrencode -t ansiutf8 "$LINK"
echo
echo "Ya da bu bağlantıyı kopyalayıp 'Yapıştır'a bas:"
echo "$LINK"
echo "(Bağlantı $SAVE/link.txt dosyasında saklandı. Kimseyle paylaşma.)"
