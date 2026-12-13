#!/usr/bin/env bash
# 다시 배포: PC에서 upload.ps1로 새 파일을 올린 뒤 VM에서 실행한다.
set -euo pipefail
sudo systemctl restart medimate-pill
sudo systemctl restart medimate-backend
sudo systemctl reload caddy || sudo systemctl restart caddy
sleep 3
systemctl --no-pager --lines=0 status medimate-pill medimate-backend caddy | grep -E "●|Active"
echo ">>> 추론 서버가 모델을 읽는 데 1~2분 걸립니다. 상태: curl -s http://127.0.0.1:8000/health"
