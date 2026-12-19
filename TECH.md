# TECH

재해이음의 기술 스택, 개발 환경, 실행 방법, 기술 규약을 정리한다. 시스템 구조는 [ARCHITECTURE.md](ARCHITECTURE.md)를 본다.

## 1. 기술 스택

| 영역 | 구성 | 상태 |
|---|---|---|
| 언어·런타임 | Java 21 | 확정 |
| Backend | Spring Boot 4.2.1, 모듈형 모놀리스 | 확정 |
| 빌드 | Gradle (Kotlin DSL), Gradle Wrapper | 확정 |
| base package | `com.example.jaehaeieum` | 확정 |
| AI Service | FastAPI, Pydantic 스키마 검증 | 기본 제안 |
| DB | PostgreSQL | 기본 제안 |
| 파일 저장 | Object Storage | 기본 제안 |
| LLM | OpenAI 멀티모달(이미지 입력·구조화 출력) 모델. AI Service가 호출한다 | 공급자 확정, 모델 미정 |
| 화면 | Next.js(App Router) 웹. 별도 저장소 [jaehae-ieum-web](https://github.com/morebig-tomorrow/jaehae-ieum-web). 프론트 전담이 없어 백엔드 A/B가 구현 | 확정 |

"기본 제안"과 "미정" 항목을 확정하면 이 표를 갱신한다.

### 현재 의존성

`build.gradle.kts` 의 의존성:

- `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`
- `org.postgresql:postgresql` (runtime)
- `spring-boot-docker-compose` (developmentOnly, 배포 jar에는 들어가지 않음)
- 테스트: `spring-boot-starter-test`, `spring-boot-starter-webmvc-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql`

JSON은 Spring Boot 4 기본인 Jackson 3(`tools.jackson.*`)을 쓴다. 의존성을 더할 때는 팀에 먼저 공유한다. 공통 빌드 파일을 여러 사람이 동시에 고치면 충돌이 나기 쉽다.

### 쓰지 않는 것

MVP에는 다음을 넣지 않는다.

- 별도 마이크로서비스, 별도 Agent 서버
- 과도한 추상화나 새 프레임워크
- 복잡한 Agent orchestration (LangGraph는 핵심 흐름이 연결된 뒤에만 선택 적용)
- 모델 학습, RAG, 실제 알림 발송, 지도 API와 도로 기반 경로 최적화(배치는 좌표 직선거리 그리디로 계산한다)

## 2. 개발 환경

- JDK 21이 필요하다. Gradle toolchain이 21을 요구한다.
- 빌드는 저장소에 포함된 Gradle Wrapper(`./gradlew`)로 한다.
- Docker가 실행 중이어야 한다. `bootRun` 이 `docker-compose.yml` 의 컨테이너를 함께 띄우기 때문이다.

### 실행

```bash
./gradlew bootRun
```

`spring-boot-docker-compose` 가 루트의 `docker-compose.yml` 을 찾아 `docker compose up` 을 실행하고, 앱이 끝나면 컨테이너를 멈춘다. 컨테이너가 이미 떠 있으면 다시 띄우지 않고 연결만 한다. 테스트(`./gradlew test`)에서는 compose를 띄우지 않는다.

### 로컬 컨테이너 (docker-compose.yml)

로컬 개발 전용이다. 운영·배포에 쓰지 않는다.

| 서비스 | 이미지 | 호스트 포트 | 용도 |
|---|---|---|---|
| postgres | `postgres:17-alpine` | 5432 (`POSTGRES_PORT` 로 변경) | 업무 DB. DB·사용자 `jaehae`, 비밀번호 `jaehae-local` (로컬 전용 값) |

- 로컬 compose는 PostgreSQL만 띄운다. AI Service는 별도로 실행한다.
- 컨테이너를 직접 다룰 때:

```bash
docker compose up -d --wait
```

```bash
docker compose down
```

DB 데이터는 `postgres-data` 볼륨에 남는다. 지우려면 `docker compose down -v` 를 쓴다. 되돌릴 수 없다.

### 테스트

```bash
./gradlew test
```

통합 테스트는 Testcontainers로 PostgreSQL을 띄우므로 Docker가 실행 중이어야 한다. 고정 AI 응답은 테스트 코드에서만 사용한다. HTTP 계약과 AI 서비스 연결 실패는 별도 통합 테스트에서 확인한다.

### 빌드

```bash
./gradlew build
```

## 3. 설정과 비밀값

- API 키, AI Service URL, DB 접속 정보는 환경 변수로 넣는다. 소스와 `application.yaml` 에 실제 값을 쓰지 않는다.
- 앱이 읽는 설정 (A 임시 이름, 팀 확인 필요):

| 설정 키 | 환경 변수 | 기본값 | 용도 |
|---|---|---|---|
| `jaehae.ai.base-url` | `JAEHAE_AI_BASE_URL` | `http://localhost:8000` | AI Service 주소 |
| `jaehae.ai.timeout` | - | `100s` | AI 호출 하나의 최대 대기 시간. AI 쪽 Agent 제한(90초)보다 길게 둔다 |
| `jaehae.storage.local-dir` | `JAEHAE_STORAGE_DIR` | `./data/uploads` | 사진 저장 위치. 저장소에 넣지 않는다(`.gitignore`) |
| `jaehae.demo.seed-data` | - | `true` | 가상 재해 사건 4건(우박, 강풍, 한파 냉해, 기한이 끝난 집중호우)을 이름 기준으로 없는 것만 등록. 새 DB에서는 우박부터 등록 |
| `jaehae.demo.seed-reports` | `JAEHAE_DEMO_SEED_REPORTS` | `true` | 조사팀 배치 시연용 가상 신고 35건을 확정 상태로 등록. 시연 농민 신고와 합쳐 남원읍 18, 성산읍 12, 표선면 6건. 업무 번호는 0002부터 쓰고 0001은 시연 농민 몫으로 비워 둔다. 조사 계획 이벤트를 내지 않아 AI를 부르지 않고 배치는 기본 60분에 면적별 추가 시간을 더해 계산된다. 리의 대략적 위치로 만든 가상 좌표가 들어 있으며, 좌표 없이 등록된 기존 가상 신고에는 시작할 때 채운다. 배치 규칙이 36건을 팀 6개(팀당 480분)에 모두 넣는다. 테스트에서는 끈다 |
| `jaehae.inspection.area-tiers` | - | 3,000㎡ 미만 0분, 10,000㎡ 미만 15분 | 예상 조사 시간에 더하는 총면적별 추가 시간. 작은 면적부터 적는다 |
| `jaehae.inspection.max-area-extra-minutes` | - | `30` | 마지막 구간 이상일 때 더하는 시간(분) |
| `jaehae.allocation.average-speed-kmh` | - | `30` | 농가 사이 이동 시간을 계산하는 평균 속도. 직선거리 기준 가정값 |
| `jaehae.allocation.unknown-travel-minutes` | - | `15` | 좌표를 모르는 농가가 낀 이동 시간(분) 가정값 |
| `jaehae.demo.clock-start` | - | `2026-12-07T09:00:00+09:00` | 시연 시계 시작 시각. 비우면 실제 현재 시각 |

- DB 접속은 로컬에서는 compose가, 배포에서는 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` 로 넣는다.
- compose의 포트 변수는 `POSTGRES_PORT` 다.
- `docker-compose.yml` 의 DB 비밀번호는 로컬 개발 전용 값이다. 배포 환경에 그대로 쓰지 않는다.
- AI Client는 설정된 AI Service 주소로 HTTP 요청을 보낸다.

## 4. 기술 규약

### API

- A 모듈은 `/api` 아래에 둔다. 요청·응답 JSON은 camelCase, AI Service와 주고받는 JSON은 snake_case다 (팀 확인 필요).
- 오류 응답은 ProblemDetail에 업무 오류 코드 `code` 를 더한다. 형식은 ARCHITECTURE.md의 API 목록 섹션에 있다.
- 로그인과 권한 검사는 MVP에 없다. 신고인은 요청 본문의 `farmerId` 로 받는다.
- 재시도할 수 있는 생성·제출 API(신고 생성, 관찰 등록, 업로드, 문서 생성)는 `Idempotency-Key` 헤더로 중복 생성을 막는다. 같은 키로 다시 보내면 처음 결과를 돌려준다. 최초 신고 확정은 이미 확정된 신고에 다시 불러도 바뀌지 않는다.
- 시각은 ISO-8601에 오프셋을 붙여 주고받고, 응답은 한국 시간(+09:00)으로 준다. 제출 시각과 재관찰 일정은 시연 시계(`global/clock/DemoClock`)를 따른다.

### 데이터

- 면적은 모두 m² 단위다. 음수와 경작 면적 초과는 코드에서 검증한다.
- 미확인 값은 `UNKNOWN` 또는 `null` 로 둔다. `0` 이나 다른 확정 값으로 바꾸지 않는다.
- 촬영 시각(`capturedAt`)과 제출 시각(`submittedAt`)은 따로 저장한다.
- 사진은 저장소(지금은 로컬 디스크)에 두고 DB에는 `storageKey` 만 저장한다. 화면용 URL은 조회할 때 만들고, AI Service에는 data URL로 보낸다.
- 업로드는 JPEG·PNG만 받는다. HEIC 같은 형식은 화면에서 JPEG로 바꿔 올린다.
- 스키마는 지금 `spring.jpa.hibernate.ddl-auto=update` 로 JPA가 맞춘다. 마이그레이션 도구와 담당자는 미결 사항이다.

### 공개 정적 파일

- 서비스 로고, 안내 이미지, 공개 가능한 시연용 파일은 [CDN 저장소](https://github.com/morebig-tomorrow/jaehae-ieum-cdn)에서 관리한다.
- CDN 기본 주소는 [https://morebig-tomorrow.github.io/jaehae-ieum-cdn/](https://morebig-tomorrow.github.io/jaehae-ieum-cdn/)이다. 파일을 참조할 때 기본 주소 뒤에 저장소 내 경로를 붙인다.
- 실제 피해 신고 사진, 현장조사 증거, 개인정보가 포함된 파일은 공개 CDN에 올리지 않는다.

### AI Client

- 모든 AI 호출은 `ai/` 모듈의 공통 AI Client를 거친다. 모듈마다 HTTP 호출을 따로 만들지 않는다.
- 신고·관찰 저장과 AI 호출은 분리한다. AI가 실패해도 저장은 끝나야 한다.
- 타임아웃, 응답 오류, 스키마 검증 실패 시 AIAnalysis를 `FAILED` 로 기록하고 수동 입력이나 재시도를 제공한다.
- 같은 분석의 중복 실행을 막는다. 이전 증거로 만든 결과를 최신 증거의 결과처럼 보여주지 않는다. A 구현은 계약 버전과 입력(신고, 관찰, 사진 ID와 촬영 대상)으로 만든 `dedupKey` 에 유니크 제약을 걸고, 실패한 분석은 키를 비워 재시도를 허용한다.
- AI 호출은 트랜잭션 밖에서 한다. 분석 기록(PROCESSING)을 먼저 저장하고, 호출이 끝나면 COMPLETED나 FAILED로 바꾼다.
- AI 입력에서 이름, 주민등록번호 같은 불필요한 개인정보를 뺀다.

## 5. 문서와 다이어그램

- 아키텍처 다이어그램은 stack-diagram으로 만들었다. 원본은 `docs/diagrams/architecture.html`, 아이콘은 `docs/diagrams/icons/`, 결과 PNG는 `docs/images/` 에 있다.
- 다시 만들 때는 원본 HTML을 고친 뒤 stack-diagram의 `build.py` 로 빌드하고, `render_png.py` 로 라이트·다크 PNG를 다시 찍는다. PNG 렌더에는 Playwright와 Chromium이 필요하다.
- 빌드된 HTML은 폰트와 아이콘이 base64로 들어가 크기가 크므로 저장소에 넣지 않는다.
