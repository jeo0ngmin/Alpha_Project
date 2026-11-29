# Oracle VM 배포 (서버 + 시연용 웹앱)

구성: `https://도메인` → Caddy(https 자동) → 백엔드 `127.0.0.1:8080` (API, 웹앱 `/app/`) → 추론 서버 `127.0.0.1:8000`.
AI는 AWS Bedrock(서울 리전, 글로벌 경로), 약봉투 글자는 CLOVA OCR, 약 정보는 식약처 공공데이터.

## 1. 직접 하는 준비 (콘솔)
1. Oracle Cloud: 인스턴스 생성 — Ubuntu 22.04, Ampere `VM.Standard.A1.Flex` 4 OCPU / 24GB, SSH 키 쌍 내려받기.
2. 인스턴스의 공용 IP를 **예약된 공용 IP**로 바꾸기 (껐다 켜도 IP 유지).
3. VCN → 보안 목록 → 수신 규칙: TCP 80, 443 (소스 0.0.0.0/0) 추가.
4. 도메인: DuckDNS 등에서 이름을 만들고 IP를 VM 공용 IP로 설정 (또는 구입한 도메인의 A 레코드).
5. Firebase 콘솔: 웹 앱 추가(apiKey·appId 확인), Authentication → 설정 → 승인된 도메인에 도메인 추가.
6. AWS: Bedrock 모델 액세스(서울)에서 Claude Opus/Sonnet/Haiku 5.5 신청, IAM 액세스 키와 Bedrock API 키 만들기.

## 2. 파일 올리기 (PC, PowerShell)
```
.\deploy\upload.ps1 -Ip 공용IP -Key C:\경로\oracle.key -Full -Keys
```
`-Full`은 모델·DB·식약처 사진(약 3GB)까지, `-Keys`는 `.mfds_service_key`, `.clova_ocr`를 올린다.

## 3. VM에서 처음 설정
```
ssh -i C:\경로\oracle.key ubuntu@공용IP
bash /opt/medimate/deploy/setup.sh 내도메인
sudo nano /etc/medimate/medimate.env      # 값 채우기 (medimate.env.example 설명 참고)
bash /opt/medimate/deploy/restart.sh
```
확인: `https://내도메인/app/` (웹앱), `https://내도메인/docs` (API 문서).

## 4. 다시 배포
- 서버 코드·웹앱을 고쳤을 때: `.\deploy\upload.ps1 -Ip 공용IP -Key ...` → VM에서 `bash /opt/medimate/deploy/restart.sh`
- 설정만 바꿀 때: VM에서 `/etc/medimate/medimate.env` 수정 → `restart.sh`
- 안드로이드 앱 화면만 바꿀 때: 서버는 그대로. 앱의 `gradle.properties`에 `medimate.apiBaseUrl=https://내도메인/` 로 빌드.

## 문제 확인
- `journalctl -u medimate-pill -n 50`, `journalctl -u medimate-backend -n 50`, `journalctl -u caddy -n 50`
- 추론 서버 상태: `curl -s http://127.0.0.1:8000/health`
