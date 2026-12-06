# 메디메이트 (Medimate)

시각장애인과 고령층을 위한 복약 도우미 안드로이드 앱입니다.
약봉투나 알약을 찍으면 어떤 약인지 찾아서 **음성으로 읽어 주고**, 복약 시간을 알려 줍니다.

> 알파프로젝트 Ⅰ · 소프트웨어학과 정영미팀 (정영미 · 신정민 · 신지은)

## 주요 기능

| 기능 | 하는 일 |
|---|---|
| **약봉투 인식** | 약봉투를 찍으면 약 이름과 복용법(1회 몇 정, 하루 몇 번, 며칠분)을 읽고, 식약처 약 정보와 사진을 함께 보여 줍니다. |
| **알약 식별** | 알약 한 개를 찍으면 각인·모양·색으로 비슷한 약 후보를 찾고, 후보마다 **일치도**를 보여 줍니다. |
| 약 상세 | 효능·성분·복용법·보관법·주의사항을 짧은 목록으로 보여 주고 읽어 줍니다. 원문은 "전체 보기"로 봅니다. |
| 복약 알림 | 내 약을 저장하고 먹을 시간에 알림을 줍니다. 복용 여부를 기록합니다. |
| 영양제 챗봇 | 증상을 말하면 규칙 표와 Claude로 건강기능식품 성분을 안내합니다. 응급 증상은 진료를 먼저 권합니다. |
| 로그인 | 전화번호, 구글, 카카오. 사용자 데이터는 Firestore에 저장됩니다. |

접근성: 모든 안내와 실패 메시지를 TTS로 읽어 주고, 버튼은 48dp 이상, 이미지에는 설명을 붙였습니다.
약 효능·주의사항은 AI가 만들지 않고 **식약처 공공데이터(e약은요, 의약품 허가정보) 원문**만 씁니다.

## 화면 예시

에뮬레이터에서 배포 서버로 실제로 돌린 화면입니다 (2026-12-06). 알약은 팀이 폰으로 찍은 사진, 약봉투는 이름·약국이 가짜인 합성 사진입니다.

**알약 식별** — 사진 등록 → 가이드 틀에 맞춰 촬영 → 후보와 일치도 → 약 상세

<table>
<tr>
<td align="center"><img src="docs/screenshots/02_pill_capture.png" width="180" alt="알약 사진 등록 화면"><br>알약 사진 등록</td>
<td align="center"><img src="docs/screenshots/03_pill_guide.png" width="180" alt="알약 촬영 가이드 틀"><br>가운데 네모 틀에 맞춰 촬영</td>
<td align="center"><img src="docs/screenshots/04_pill_candidates.png" width="180" alt="알약 후보 목록과 일치도"><br>후보마다 일치도 표시</td>
<td align="center"><img src="docs/screenshots/05_pill_detail.png" width="180" alt="약 상세 화면"><br>약 상세</td>
</tr>
</table>

**약봉투 인식** — 사진 등록 → 가로 틀에 맞춰 촬영 → 인식된 약과 복용법

<table>
<tr>
<td align="center"><img src="docs/screenshots/06_bag_capture.png" width="180" alt="약봉투 사진 등록 화면"><br>약봉투 사진 등록</td>
<td align="center"><img src="docs/screenshots/07_bag_guide.png" width="180" alt="약봉투 촬영 가이드 틀"><br>가로 틀에 맞춰 촬영</td>
<td align="center"><img src="docs/screenshots/08_bag_result.png" width="180" alt="약봉투 분석 결과"><br>약 이름·복용법·식약처 사진</td>
<td align="center"><img src="docs/screenshots/01_home.png" width="180" alt="홈 화면"><br>홈</td>
</tr>
</table>

촬영 가이드 화면의 배경은 에뮬레이터의 가상 카메라 장면입니다. 실제 폰에서는 카메라 화면 위에 같은 틀이 겹쳐 보입니다.

**일치도**는 사진과 약 정보가 얼마나 비슷한지를 나타내는 점수이며, 맞을 확률이 아닙니다. 서버가 한 약으로 확신하면(1위 점수가 60% 이상이고 2위와 차이가 나며, 각인이 맞거나 사진 모양이 매우 닮음) 후보 목록 없이 바로 약 상세로 갑니다.

## 구조

```
[안드로이드 앱 (app/)] ──사진──▶ [백엔드 (backend/, Spring Boot)] ──▶ [추론 서버 (pill-classifier/, Python)]
        │                              │                                 ├─ 약봉투: CLOVA OCR → Claude 정리 → 식약처 품목 대조
        │                              │                                 └─ 알약: 각인 OCR + 모양·색 + 임베딩 → 후보와 일치도
        │                              └──▶ 식약처 e약은요·허가정보 (약 설명)
        └──▶ Firebase (로그인, 내 약·복약 일정 저장)
```

| 폴더 | 내용 | 자세한 문서 |
|---|---|---|
| `app/` | 안드로이드 앱 (Java, 패키지 `com.medimate`) | [설계 문서](docs/설계문서.md) |
| `backend/` | API 서버. 사진을 받아 추론 서버에 넘기고 약 정보를 붙여 돌려줌. 시연용 웹 앱(`/app/`)도 제공 | [backend/README.md](backend/README.md) |
| `pill-classifier/` | 알약 식별·약봉투 인식 추론 서버, 평가 스크립트 | [pill-classifier/README.md](pill-classifier/README.md) |
| `deploy/` | Oracle VM 배포 스크립트 | [deploy/README.md](deploy/README.md) |
| `docs/` | 요구사항·기술 설계·API 명세, 화면 사진 | [docs/README.md](docs/README.md) |

## 실행하기

### 앱

1. Android Studio(최신 안정 버전)로 프로젝트 폴더를 엽니다.
2. 아래 두 파일을 준비합니다. **둘 다 Git에 올리지 않습니다.**
   - `app/google-services.json` — Firebase 콘솔에서 받은 파일 (팀원에게 받기)
   - `secrets.properties` (프로젝트 루트) — 필요한 키 이름은 아래 표
3. 실행합니다. 앱은 기본으로 **배포 서버**에 연결됩니다.
   PC에서 띄운 백엔드를 쓰려면 `gradle.properties`의 `medimate.apiBaseUrl`을 `http://10.0.2.2:8080/`(에뮬레이터)로 바꿉니다.

| `secrets.properties` 키 | 용도 | 없으면 |
|---|---|---|
| `KAKAO_NATIVE_APP_KEY` | 카카오 로그인 | 카카오 로그인만 안 됨 |
| `SERVER_BASE_URL` | 영양제 챗봇의 Claude 요청을 백엔드가 대신 보냄 | `CLAUDE_API_KEY`로 직접 호출 |
| `CLAUDE_API_KEY` | 위 서버 주소가 없을 때만 씀 | 챗봇 증상 파악 안 됨 |
| `DATA_GO_KR_SERVICE_KEY` | 공공데이터포털 인증키 | 앱에서 직접 하는 식약처 조회 안 됨 |

자세한 설정(Firebase·카카오 콘솔 작업, 키 해시 등)은 [설계 문서](docs/설계문서.md) 3장과 7장에 있습니다.

### 서버 (PC에서)

창 두 개에서 각각 켭니다. Java 21 이상과 Python이 필요합니다.

```
pill-classifier\run_server.bat
backend\run_backend.bat
```

- `http://localhost:8080/docs`에서 API를, `http://localhost:8080/app/`에서 웹 앱을 시험할 수 있습니다.
- 키 파일은 모두 `pill-classifier/` 폴더에 둡니다 (Git에 올리지 않음).

| 키 파일 | 내용 | 없으면 |
|---|---|---|
| `.anthropic_key` | Claude API 키 | 알약은 사진 분석만으로 식별, 약봉투 인식 안 됨 |
| `.clova_ocr` | CLOVA OCR 주소와 Secret | 약봉투 글자를 못 읽음 |
| `.mfds_service_key` | 공공데이터포털 인증키 | 약 설명 없이 응답 |

배포 서버는 Claude를 AWS Bedrock으로 부릅니다. 설정은 [deploy/README.md](deploy/README.md)를 보세요.

### 배포 (Oracle VM)

```powershell
.\deploy\upload.ps1 -Ip 공용IP -Key C:\경로\oracle.key
```

그다음 VM에서 `bash /opt/medimate/deploy/restart.sh`를 실행합니다. 처음 설정은 [deploy/README.md](deploy/README.md)에 있습니다.

## 문서

| 문서 | 내용 |
|---|---|
| [설계 문서](docs/설계문서.md) | 앱 설계 기록: 기능별 설계, 구현 순서와 진행 상황, 자주 나는 오류, 보안 규칙. 15장은 2026-12 시연 피드백 반영 내용 |
| [docs/README.md](docs/README.md) | 요구사항 정의서, 기술 설계서, AI·OCR 연동 설계서, API 명세서 |
| [backend/README.md](backend/README.md) | API 목록, 데이터 저장 위치 |
| [pill-classifier/README.md](pill-classifier/README.md) | 알약 식별 방식, 점수 계산, 평가 결과, 약봉투 인식 |

## 보안

- `secrets.properties`, `local.properties`, `google-services.json`, `pill-classifier/`의 키 파일은 **절대 커밋하지 않습니다.** 실수로 올렸다면 커밋을 지워도 소용없으니 바로 재발급하세요.
- 약봉투·알약 사진과 요청 본문은 로그로 남기지 않습니다. 서버에 올린 사진은 7일 뒤 자동으로 지워집니다.
