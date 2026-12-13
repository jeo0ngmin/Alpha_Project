#!/usr/bin/env bash
# Oracle VM(Ubuntu 22.04, Ampere ARM) 처음 설정. 한 번만 실행한다:  bash setup.sh 도메인
# 하는 일: Java·Python·Caddy 설치, 방화벽 80/443 열기, 추론 서버 가상환경, 서비스 등록.
# 파일(코드·모델·데이터·jar)은 PC에서 upload.ps1로 먼저 올려 둔다.
set -euo pipefail
DOMAIN="${1:?사용법: bash setup.sh 내도메인 (예: medimate.duckdns.org)}"

# iptables-persistent가 설치 중에 묻는 창을 띄우지 않게 한다
export DEBIAN_FRONTEND=noninteractive
echo iptables-persistent iptables-persistent/autosave_v4 boolean true | sudo debconf-set-selections
echo iptables-persistent iptables-persistent/autosave_v6 boolean true | sudo debconf-set-selections
sudo apt-get update
sudo -E apt-get install -y openjdk-21-jre-headless python3-venv python3-pip libgl1 libglib2.0-0 \
  debian-keyring debian-archive-keyring apt-transport-https curl iptables-persistent

# Caddy (공식 저장소)
if ! command -v caddy >/dev/null; then
  curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/gpg.key' | sudo gpg --dearmor -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
  curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt' | sudo tee /etc/apt/sources.list.d/caddy-stable.list
  sudo apt-get update
  sudo apt-get install -y caddy
fi

# Oracle Ubuntu 이미지는 VM 안의 방화벽이 80/443을 막고 있다 (콘솔의 보안 목록과 별개)
# 허용 규칙은 맨 끝 REJECT 규칙보다 앞에 넣어야 한다 (이미지마다 REJECT 위치가 다르다)
for port in 80 443; do
  if ! sudo iptables -C INPUT -m state --state NEW -p tcp --dport "$port" -j ACCEPT 2>/dev/null; then
    reject_line=$(sudo iptables -L INPUT --line-numbers -n | awk '$2=="REJECT" {print $1; exit}')
    sudo iptables -I INPUT "${reject_line:-1}" -m state --state NEW -p tcp --dport "$port" -j ACCEPT
  fi
done
sudo netfilter-persistent save

# 추론 서버 가상환경
cd /opt/medimate/pill-classifier
python3 -m venv .venv
.venv/bin/pip install --upgrade pip
.venv/bin/pip install -r requirements-server.txt

# 설정 파일 (값은 직접 채운다)
sudo mkdir -p /etc/medimate
if [ ! -f /etc/medimate/medimate.env ]; then
  sudo cp /opt/medimate/deploy/medimate.env.example /etc/medimate/medimate.env
  sudo chmod 600 /etc/medimate/medimate.env
  echo ">>> /etc/medimate/medimate.env 에 값을 채운 뒤 restart.sh 를 실행하세요."
fi
mkdir -p /opt/medimate/backend/data/files

# 서비스 등록
sudo cp /opt/medimate/deploy/medimate-pill.service /opt/medimate/deploy/medimate-backend.service /etc/systemd/system/
sed "s/medimate.example.duckdns.org/${DOMAIN}/" /opt/medimate/deploy/Caddyfile | sudo tee /etc/caddy/Caddyfile >/dev/null
sudo systemctl daemon-reload
sudo systemctl enable medimate-pill medimate-backend caddy
echo ">>> 설정 끝. medimate.env를 채웠으면: bash /opt/medimate/deploy/restart.sh"
