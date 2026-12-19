# ARCHITECTURE

재해이음의 구성 요소, 모듈 경계, 데이터 계약, 상태 전이, API, AI 연동 계약을 정리한다. 기술 선택과 실행 방법은 [TECH.md](TECH.md), 팀이 아직 정하지 않은 항목은 [.claude/rules/open-decisions.md](.claude/rules/open-decisions.md)를 본다.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/architecture-dark.png">
  <img alt="재해이음 시스템 아키텍처" src="docs/images/architecture.png">
</picture>

## 1. 구성 요소

| 구성 요소 | 역할 |
|---|---|
| 농민 모바일 웹 | 최초 신고, 사진 업로드, AI 검토 결과 확인, 추가 피해 기록. 화면은 모두 별도 저장소 `jaehae-ieum-web`(Next.js)에 있다 |
| 관리자 대시보드 | 신고 목록, 타임라인, 보완 검토, 조사팀 배치 승인 |
| 현장조사 모바일 웹 | 맞춤 체크리스트, 측정값, 현장 사진 입력 |
| Backend (Spring Boot) | 사건·관찰·증거·상태 관리, 배치 규칙, 문서 버전 관리. 하나의 애플리케이션 안에서 모듈로 나눈다 |
| AI Service (FastAPI) | 이벤트별 입력을 받아 구조화된 JSON 결과를 반환 |
| 업무 DB | Report, Observation, Analysis, Inspection 등 업무 데이터 |
| Object Storage | 시점별 증거 사진과 현장 사진 |

핵심 원칙은 두 가지다.

- **사건 중심**: `report_id` 하나에 최초 신고, 추가 관찰, 증거, AI 분석, 보완 요청, 배정, 조사, 문서가 모두 연결된다.
- **원본 보존**: 최초 신고를 확정한 뒤에는 원본을 고치지 않는다. 이후 변화는 새 Observation과 검토 이력으로 쌓는다.

## 2. 모듈 구조

저장소 루트가 곧 백엔드 프로젝트다. 각 모듈은 필요한 만큼만 controller, service, repository, entity, dto를 둔다.

```text
src/main/java/com/example/jaehaeieum/
├── disaster/      # A  재해 유형, 발생일, 신고 기간
├── report/        # A  신고 초안, 제출, 원본 보존, 상세 조회 (관리자 목록 조회는 B와 협의)
├── observation/   # A  최초·추가 관찰, 피해 타임라인
├── evidence/      # A  사진 업로드, 메타데이터
├── analysis/      # A  AI 신고 검토 결과와 이력
├── farmer/        # A  신고자 프로필과 등록 농지(밭 이름). 로그인 없는 시연용
├── supplement/    # B  저장된 보완 요청의 검토 상태와 기록
├── allocation/    # B  조사팀, 가용 시간, 배정 제약과 승인
├── inspection/    # B  조사 계획, 체크리스트, 현장 측정값
├── document/      # B  조사대장 초안과 버전
├── ai/            # 공통 AI Client
└── global/        # 공통 설정, 예외, 응답
```

### 모듈 간 호출 규칙

- 다른 모듈의 테이블을 직접 수정하지 않는다. 소유 모듈의 서비스나 합의된 인터페이스를 호출한다.
- Report 상태 갱신은 A의 Report 서비스가 제공하는 전이 메서드를 B가 호출한다.
- 관리자 신고 목록은 Report의 공개 조회 기능을 쓴다. B가 Report의 영속성 구조를 바꾸거나 복제하지 않는다.
- 새 관찰 이벤트를 받으면 B가 조사 계획·배정에 "변경 필요"를 표시한다. B는 확정 배정을 자동으로 바꾸지 않는다.

### A가 B에 제공하는 것 (A 임시 구현, 팀 확인 필요)

A는 Spring 이벤트를 발행한다. B는 `@TransactionalEventListener(AFTER_COMMIT)`로 처리하고 자체 변경을 새 트랜잭션에 저장한다.

| 이벤트 | 발행 시점 | B가 할 일 |
|---|---|---|
| `report.ReportSubmittedEvent(reportId, reportNumber)` | 최초 신고 확정 | 조사 계획 생성(`/ai/plan`) |
| `observation.ObservationRecordedEvent(reportId, observationId, afterDeadline)` | 추가 관찰 등록 | 조사 계획·배정에 "변경 필요" 표시. afterDeadline이면 공식 보완 접수 여부 검토 |

호출해서 쓰는 공개 메서드:

- `ReportService.changeStatus(reportId, target)`: 배정, 현장조사, 담당자 확인 때의 상태 전이. 정해진 순서가 아니면 409.
- `ReportService.findSummaries(status)`: 관리자 신고 목록용 조회. status가 null이면 전체.
- `TimelineService.timeline(reportId)`: 관찰, 사진, AI 분석, 재관찰 일정. 보완 이력은 별도의 보완 요청 조회 API로 제공한다.

## 3. 데이터 계약

| 객체 | 필수 데이터 | 담당 |
|---|---|---|
| DisasterEvent | id, disasterType, name, occurredAt, reportingDeadline | A |
| Report | id, reportNumber(확정 때 부여), disasterEventId, farmerId, location, latitude·longitude(nullable, 농지 좌표 WGS84. 동선 계산용이라 API 응답과 AI 요청에는 싣지 않는다), region(권역), cropType, cultivationAreaM2, initialDamageAreaM2, reportedAt, status, monitoringStatus, supplementUnavailableReason(nullable, 보완 불가 사유) | A |
| Observation | id, reportId, observationType(INITIAL / FOLLOW_UP), observedAt, submittedAt, description, symptoms(증상 목록), estimatedDamageAreaM2, afterDeadline | A |
| MonitoringCheckpoint | id, reportId, dayNumber, dueDate, tasks, observationId(기록되면 연결) | A |
| Evidence | id, observationId 또는 현장조사 참조, storageKey, originalFilename, contentType, capturedAt, uploadedAt, source(FARMER / INSPECTOR), subject(촬영 대상, AI 계약의 PhotoSubject), replacedAt(nullable, 초안에서 새 사진으로 대체한 시각) | A (조사 사진은 B 협의) |
| FarmerProfile | farmerId(PK, 시연용 식별자), name, phone, birthDate, verified, bankName, accountNumber, 동의 여부 4개, completedAt, updatedAt. 시연에는 가상 값만 쓴다 | A |
| FarmerFarmland | seq, farmerId, parcelId, name(사용자가 정한 농지 이름), address, region, cropType, cultivationAreaM2, sortOrder. 프로필 저장 때 목록 전체를 다시 쓴다 | A |
| AIAnalysis | id, reportId, observationId, agentType, status, source(LIVE), nextAction, result, errorMessage, evidenceIds, comparedObservationIds, createdAt, completedAt | A·B 공통 계약, A 관리 |
| SupplementRequest | id, reportId, observationId, document, reviewStatus | B |
| Team | id, availableMinutes, permittedRegions | B |
| Assignment | id, teamId, reportId, estimatedMinutes(조사 시간), travelMinutes(직전 방문지에서 오는 시간, 그날 첫 방문은 0), visitOrder, status | B |
| Inspection | id, reportId, checklistResults, itemResults(항목별 실측량), inspectedDamageAreaM2(기존 면적), evidenceIds, notes | B |
| FruitCount | id, reportId, damageItemNo(nullable), zoneNo, treeNo, growthStage, 앞·뒤·바닥 사진 ID, status, nextAction, suggestion(AI 제안값 원문), source, errorMessage, confirmedFallenCount·confirmedAttachedCount·confirmedAt(조사자 확정값, 확정 전 null), createdAt | B |
| Document | id, inspectionId, reportId, version, content, createdAt | B |

### 관계

```text
DisasterEvent 1 ── N Report
FarmerProfile 1 ── N FarmerFarmland
Report        1 ── N Observation
Report        1 ── N MonitoringCheckpoint
Observation   1 ── N Evidence
Report        1 ── N SupplementRequest / Assignment / Inspection / FruitCount
Inspection    1 ── N Document
```

### 구현보고서와 다른 점

구현보고서의 데이터 표는 요약본이다. 둘이 다르면 이 문서를 따른다.

- Evidence는 `image_url` 대신 `storageKey` 를 저장하고, 화면용 URL은 조회할 때 만든다.
- AIAnalysis의 `comparedObservationIds` 는 과거 시점 비교 기록을 읽기 위해 유지한다. 새 신고 검토에서는 비어 있다.
- Document는 Inspection의 필드로 합치지 않고 별도 엔티티로 버전을 관리한다.

A 모듈의 구현 기준(팀 확인 필요):

- ID는 Long 자동 증가. 업무 번호 `JEJU-{연도}-{4자리}` 는 Report.reportNumber에 따로 둔다.
- Report.damageItems는 신고 항목별 시설명, 총면적, 피해물량 값과 단위를 보존한다. Observation.itemEstimates는 추가 관찰의 항목별 신고인 추정값이다. 사진은 damageItemNo로 피해 항목에 연결하며 미지정 상태도 지원한다. 기존 단일 작물·면적 신고는 AI 호출에서 첫 번째 항목으로 변환한다. 앱의 기존 단일 면적 필드는 항목이 하나이고 단위가 ㎡일 때만 함께 제공한다.
- 모듈 사이는 엔티티 연관관계 대신 ID 컬럼으로 잇는다. 외래키 제약은 두지 않았다.
- Observation.afterDeadline은 제출 시각과 재해 사건의 신고 기한을 비교해 제출 때 한 번 저장한다.

## 4. 상태 전이

```mermaid
stateDiagram-v2
    direction LR
    [*] --> DRAFT
    DRAFT --> SUBMITTED: 최초 신고 확정
    SUBMITTED --> ASSIGNED: 배정 승인
    ASSIGNED --> IN_PROGRESS: 현장조사 시작
    IN_PROGRESS --> INSPECTED: 조사 결과 등록
    INSPECTED --> CONFIRMED: 담당자 확인
```

```text
MonitoringStatus:        NOT_STARTED -> MONITORING   (A 임시 값, 팀 확인 필요)
AnalysisStatus:          PENDING -> PROCESSING -> COMPLETED / FAILED
SupplementReviewStatus:  PENDING -> ACCEPTED / DEFERRED / NEEDS_REVIEW
```

- ReportStatus, monitoringStatus, 보완 검토 상태는 서로 독립이다. 그래서 조사 배정과 재관찰이 동시에 진행될 수 있다.
- CONFIRMED는 담당자가 기록을 확인했다는 뜻이며 공식 재해 인정이 아니다.
- 현장조사 이후 새 피해가 들어왔을 때의 "재검토 필요" 표현 방식은 미결 사항이다.

## 5. 주요 흐름

### 최초 신고

사진을 등록할 때는 AI를 부르지 않는다. 사진별 적합·다시 찍기 판정은 초안을 만든 뒤 `/ai/review` 한 번으로 신고 검토와 함께 받는다([AI 계약 v0.9](https://github.com/morebig-tomorrow/jaehae-ieum-ai/pull/19)).

1. 웹에서 `POST /evidences` 로 사진을 올리고 `POST /reports` 로 초안과 초기 Observation을 만든다. 등록 농지가 한 곳이면 주소, 권역, 작물, 경작 면적을 가져온다. 여러 곳이면 농민이 초안에서 해당 농지를 고른다. 새 사진 초안의 최초 관찰 시각은 앱에 사진을 기록한 시각이다. 사진 자체의 촬영 시각은 별도로 보존하며 알 수 없으면 비워 둔다.
2. `POST /reports/{id}/review`: 필수 입력은 백엔드가 검증하고, 사진은 `/ai/review` 가 분석한다. 결과는 AIAnalysis로 저장한다. 이미 분석한 사진은 이전 결과를 넘겨 다시 분석하지 않는다.
3. `next_action=RETAKE_PHOTOS` 이면 다시 찍은 사진을 `POST /evidences` 로 올리고 `PATCH /reports/{id}` 에 `evidenceIds`(새 사진)와 `replacedEvidenceIds`(이전 사진)를 함께 보낸 뒤 재검토한다. 사진을 더할 때는 `evidenceIds` 만 보낸다. 다시 찍기와 추가 촬영은 권장일 뿐 제출을 막지 않는다. 사진이 한 장도 없으면 보완 불가 사유를 기록해야 제출할 수 있다.
4. 농민이 초안을 확인하고 직접 제출하면 `POST /reports/{id}/submit` 이 원본과 초기 증거를 확정하고 기본 재관찰 일정(3일 차, 5일 차)을 등록한다. 주소, 권역, 작물, 최초 관찰 시각은 제출에 필요하다. 경작 면적과 농민 추정 피해 면적이 미확인이면 `null` 로 제출할 수 있다. 공무원 신고 목록에는 제출된 건이 표시된다.

AI 호출이 실패해도 1, 3, 4는 진행된다.

### 추가 관찰

1. `POST /reports/{id}/observations`: 같은 사건에 새 Observation을 추가한다. 재해·농지 정보는 기존 사건에서 가져온다.
2. 조사 계획·배정에 "변경 필요" 표시를 남긴다.

### 조사와 문서

1. `GET /reports/{id}/inspection-plan`: `/ai/plan` 이 만든 최신 계획과 체크리스트를 조회한다.
2. `POST /allocations` 로 배치안을 만들고, 관리자가 `POST /allocations/{id}/confirm` 으로 승인한다.
3. `POST /reports/{id}/inspections/start`: 배정된 사건의 조사를 시작한다. `POST /reports/{id}/inspections`로 체크 결과, 측정 면적, 현장 사진을 등록한다.
   - 조사 중에 표본 나무의 낙과·착과 수를 사진으로 세려면 `POST /reports/{id}/fruit-counts` 로 제안값을 받고 `PATCH /reports/{id}/fruit-counts/{countId}` 로 조사자 확정값을 저장한다. 아래 과실 카운트 섹션을 따른다.
4. `POST /reports/{id}/documents`: 조사대장 초안을 만들고 버전을 저장한다. 담당자가 검토·수정하고 `POST /reports/{id}/documents/{documentId}/confirm`으로 최신 버전을 확인한다.

신고 확정 이벤트로 초기 계획을 만든다. AI 호출 실패 시 공통 점검 항목 4개와 복잡도 MEDIUM(기본 60분)을 저장하고 실패 사유를 표시한다. 계획 생성에 반영한 마지막 관찰과 현재 기록을 비교해 추가 자료가 있으면 변경 필요를 보여준다. 조사 이후 제출된 자료는 계획을 갱신한 뒤에도 재검토 필요로 유지된다.

현장조사 결과에 `inspectorName`, `inspectedAt`, `checklistResults`, `inspectedDamageAreaM2`, `evidenceIds`, `notes`, `damageScopeNote`, `relevanceNote`를 쓴다. 미측정 면적은 null로 저장한다. 현장 사진은 공통 업로드에서 받은 `INSPECTOR` 사진 ID로 연결하고 한 장을 여러 조사에 재사용하지 않는다.

계획 갱신·시간 조정과 초안 의견 수정의 HTTP 경로는 팀 합의 전이다. 서비스에서 조사 시작·담당자 확인은 Report 상태 전이를 호출하고, 의견을 수정할 때는 새 문서 버전을 만든다. 조사대장 수치와 근거 ID는 생성 시점의 신고·관찰·현장 기록을 보존한다.

## 6. API 목록

경로는 공통 prefix를 뺀 상대 경로다. A 모듈은 `/api` 를 prefix로 쓴다 (팀 확인 필요). 구현 상태는 현재 브랜치를 기준으로 표시한다.

| Method | Path | 설명 | 담당 | 구현 |
|---|---|---|---|---|
| POST | /reports | 신고 초안과 초기 관찰 생성. 선택 입력 `latitude`·`longitude`(농지 좌표, 한쪽만 보내면 400 `INVALID_COORDINATES`). `Idempotency-Key` 헤더 지원 | A | 구현 |
| GET | /reports/{id} | 신고 상세(최초 관찰, 사진, 최근 AI 검토, 빠진 필수 입력) | A | 구현 |
| GET | /farmers/{farmerId}/reports | 농민 화면의 내 신고 목록(초안 포함, 최신순). 관리자 목록과 별개 | A | 구현 |
| GET | /farmers/{farmerId}/profile | 신고자 프로필과 등록 농지(밭 이름 포함) 조회. 미등록이면 404 | A | 구현 |
| PUT | /farmers/{farmerId}/profile | 신고자 프로필 및 등록 농지 목록 전체 저장·갱신 | A | 구현 |
| PATCH | /farmers/{farmerId}/profile/farmlands/{parcelId} | 등록 농지 이름 변경(1~30자, 아니면 400 `INVALID_FARMLAND_NAME`) | A | 구현 |
| DELETE | /farmers/{farmerId}/profile | 신고자 프로필 및 등록 농지 초기화(시연 재시작) | A | 구현 |
| PATCH | /reports/{id} | 제출 전 초안 수정. 좌표 없이 `location` 만 바꾸면 이전 좌표를 지운다. `replacedEvidenceIds` 로 사진 대체. 확정 후에는 409 | A | 구현 |
| POST | /reports/{id}/review | 신고서·사진 AI 검토. 재검토도 같은 API. 입력이 같으면 이전 결과 반환 | A | 구현 |
| POST | /reports/{id}/submit | 최초 신고 확정, 업무 번호 부여, 기본 재관찰 일정 등록. 사진이 없으면 보완 불가 사유 필수 | A | 구현 |
| POST | /evidences | 사진 업로드(multipart: file, capturedAt, source, subject), 식별자 반환. JPEG·PNG만 받는다. `Idempotency-Key` 지원 | A | 구현 |
| GET | /evidences/{id} | 사진 메타데이터 | A | 구현 |
| GET | /evidences/{id}/content | 사진 파일 | A | 구현 |
| POST | /reports/{id}/observations | 추가 관찰 등록. `Idempotency-Key` 지원. 기한 후 자료도 저장 | A | 구현 |
| GET | /observations/{id} | 관찰 하나와 사진 | A | 구현 |
| GET | /reports/{id}/timeline | 관찰, 사진, 분석, 재관찰 일정 조회. 보완 이력은 보완 요청 조회 API 사용 | A | 구현 |
| GET | /disasters | 재해 사건 목록 (ID 오름차순, 신고 양식용) | A | 구현 |
| GET | /demo/clock | 시연 시계 현재 시각 | A | 구현 |
| POST | /demo/clock/advance | 시연 날짜 진행 (`{"days": 2}`) | A | 구현 |
| PUT | /demo/clock | 시연 시각 지정 (`{"now": "2026-12-07T09:00:00+09:00"}`) | A | 구현 |
| POST | /demo/clock/reset | 설정한 시작 시각으로 되돌림 | A | 구현 |
| GET | /reports | 관리자 신고 목록 (`ReportService.findSummaries` 사용). `status` 생략 시 제출 이후 상태 조회 | B | 구현 |
| GET | /reports/{id}/supplements | 사건의 보완 요청·초안·검토 상태 조회 | B | 구현 |
| PATCH | /supplements/{id} | `reviewStatus`를 ACCEPTED, DEFERRED, NEEDS_REVIEW 중 하나로 변경 | B | 구현 |
| GET | /reports/{id}/inspection-plan | 최신 조사 계획, 변경·재검토 필요 여부 조회 | B | 구현 |
| GET | /teams | 조사팀과 권역·가용 시간 조회 | B | 구현 |
| POST | /allocations | 배치안 생성. 선택 입력 `urgentReportIds`, `Idempotency-Key` 지원 | B | 구현 |
| GET | /allocations/{id} | 배치안, 방문 순서, 미배정 사건, 변경 필요 표시 조회 | B | 구현 |
| POST | /allocations/{id}/confirm | 배치 승인 및 Report 상태 전이. 재호출 시 승인 결과 반환 | B | 구현 |
| POST | /reports/{id}/inspections/start | 조사 시작. 배정 후 호출하며 응답은 204. 조사 진행 중 재호출도 204 | B | 구현 |
| POST | /reports/{id}/inspections | 현장조사 결과 등록. `Idempotency-Key` 지원 | B | 구현 |
| POST | /reports/{id}/fruit-counts | 표본 나무 사진 세 장으로 낙과·착과 수 제안 요청. 조사 진행 중에만 가능 | B | 구현 (AI 쪽은 구현 전) |
| GET | /reports/{id}/fruit-counts | 사건의 과실 카운트 제안값과 확정값 조회 | B | 구현 |
| PATCH | /reports/{id}/fruit-counts/{countId} | 조사자 확정값(`fallenCount`, `attachedCount`) 저장. 조사 결과 등록 전까지 수정 가능 | B | 구현 |
| POST | /reports/{id}/documents | 조사대장 초안 생성. `Idempotency-Key` 지원 | B | 구현 |
| GET | /reports/{id}/documents | 조사대장 버전 조회. 최신 버전부터 반환 | B | 구현 |
| POST | /reports/{id}/documents/{documentId}/confirm | 최신 버전 확인, Report를 CONFIRMED로 전이. 확인된 문서를 200으로 반환하며 재호출 시 확인 시각을 유지. 이전 버전은 409 | B | 구현 |
| PATCH | /reports/{id}/documents/{documentId}/opinion | 최신 초안의 담당자 의견(`opinions`)을 새 버전으로 저장. 조사 측정값과 기존 버전은 보존 | B | 구현 |

### 초안 사진 대체

`PATCH /reports/{id}` 의 `replacedEvidenceIds` 는 초안에서 뺄 이전 사진이다. 대신할 새 사진을 같은 요청의 `evidenceIds` 에 담는다.

- 이전 사진의 파일, 메타데이터, 관찰 연결, 과거 분석은 지우지 않는다. `replacedAt` 만 기록하고 신고 상세, 타임라인, 다음 AI 검토의 현재 사진에서 뺀다. 이전 사진은 `GET /evidences/{id}` 로 계속 조회할 수 있다.
- 새 사진을 연결하지 못하면 대체도 함께 취소된다. 같은 요청을 다시 보내면 바뀌는 것 없이 200을 돌려준다.
- 초안 수정과 최초 신고 확정은 신고 행을 잠그고 처리한다. 확정 뒤에는 사진을 대체할 수 없다.

| 잘못된 요청 | 응답 |
|---|---|
| 없는 사진 ID | 404 `NOT_FOUND` |
| 다른 신고의 사진이거나 이 초안에 연결되지 않은 사진 | 400 `EVIDENCE_NOT_IN_DRAFT` |
| 새 사진 수가 대체할 사진보다 적음(이미 초안에 있는 사진은 세지 않음) | 400 `REPLACEMENT_REQUIRED` |
| 같은 ID를 `evidenceIds` 와 `replacedEvidenceIds` 에 함께 보냄 | 400 `INVALID_REPLACEMENT` |
| 이미 대체된 사진을 다른 사진으로 다시 대체하거나 초안에 다시 연결 | 409 `EVIDENCE_REPLACED` |
| 새 사진이 다른 관찰에 이미 연결됨 | 409 `EVIDENCE_ALREADY_ATTACHED` |
| 확정된 신고 | 409 `REPORT_ALREADY_SUBMITTED` |

### 오류 응답

오류 응답은 RFC 9457 ProblemDetail(`status`, `title`, `detail`)에 업무 오류 코드 `code` 를 더한다. 예: `MISSING_FIELDS`, `INVALID_AREA`, `REPORT_ALREADY_SUBMITTED`, `EVIDENCE_OR_REASON_REQUIRED`.

### 조사팀 배치 동작

- 배치안은 시연 시계 기준 당일의 미배정 `SUBMITTED` 사건을 대상으로 한다. 관리자가 긴급으로 승인한 사건 ID를 생성 요청의 `urgentReportIds`로 전달한다.
- 팀이 하루에 쓰는 시간은 조사 시간의 합과 농가 사이 이동 시간의 합이다. 그날 이미 확정한 방문도 포함한다.
  - 조사 시간(`estimatedMinutes`) = 복잡도별 기본 시간(LOW 30분, MEDIUM 60분, HIGH 90분) + 신고 총면적별 추가 시간(3,000㎡ 미만 0분, 10,000㎡ 미만 15분, 그 이상 30분). 담당자가 조정한 시간(`adjustedMinutes`)이 있으면 그 값만 쓴다. 조사 계획이 없으면 MEDIUM으로 본다. AI가 준 `estimated_minutes` 는 쓰지 않는다.
  - 이동 시간(`travelMinutes`) = 농지 좌표의 직선거리 ÷ 평균 속도(30km/h), 분 단위 올림. 실제 도로 시간이 아닌 가정값이다. 한쪽이라도 좌표를 모르면 15분으로 본다. 출발지를 정하지 않아 그날 첫 방문지까지의 이동은 0분이다.
- 긴급 건을 먼저, 갈 수 있는 팀 가운데 가장 가까운 팀에 넣는다. 그다음 팀마다 마지막 방문지에서 가장 가까운 농가를 남은 시간 안에서 이어 붙인다(그리디). 거리가 같으면 신고 시각이 빠른 건이 먼저이고, 빈 팀의 첫 방문지는 가장 오래 기다린 건이다. 허용 권역이 적은 팀부터 채운다.
- 허용 권역이 아니거나 시간이 모자란 건은 `unassignedReportIds` 에 남긴다. `visitOrder` 는 실제 이동 순서다.
- 승인 시 같은 트랜잭션에서 이동 시간을 다시 계산해 가용 시간과 권역을 확인하고 각 사건을 `ASSIGNED`로 전이한다. 제안 후 새 관찰, 예상 시간이나 이동 시간 변경이 감지된 배치안은 `ALLOCATION_REPLAN_REQUIRED` 오류로 돌려준다.
- 새 관찰 이벤트는 기존 확정 배정을 보존하면서 `changeObservationId`와 기한 후 자료 표시를 기록한다. 데모 데이터 설정이 켜지고 팀 테이블이 비어 있으면 가상 팀 여섯 개(팀당 480분, 조사와 이동을 합친 8시간 가정)를 등록한다. 이동 시간을 계산하기 전에 만든 360분짜리 가상 팀은 시작할 때 480분으로 바꾼다.

### 과실 카운트

대표 나무 한 그루마다 앞면, 뒷면, 나무 아래 바닥 사진을 `POST /evidences` (`source=INSPECTOR`)로 올린 뒤 아래 요청을 보낸다.

```json
{
  "zoneNo": 3, "treeNo": 3, "damageItemNo": 1, "growthStage": "수확기",
  "frontEvidenceId": 11, "backEvidenceId": 12, "groundEvidenceId": 13
}
```

- 응답의 `suggestion` 은 AI 결과 원문(`fallen_count`, `attached_count`, `fallen_rate`, `counter`, `photos[]`, `notes[]`)이고 `confirmed` 는 조사자 확정값(`fallenCount`, `attachedCount`, `fallenRate`, `confirmedAt`)이다. 확정 전에는 `confirmed` 가 null이다. 확정해도 제안값은 바뀌지 않는다.
- `nextAction` 이 `CONFIRM_MEASUREMENT` 이면 조사자가 값을 확인·수정해 확정한다. `RETAKE_PHOTOS` 이면 개수는 null이고, 잘 나온 사진의 ID는 그대로 두고 다시 찍은 사진의 ID만 바꿔 세 장을 모두 다시 보낸다. AI가 실패하면 `status=FAILED`, `MANUAL_INPUT` 이다. 어느 경우든 조사자가 직접 센 값을 확정할 수 있어 현장조사를 막지 않는다.
- 같은 나무를 같은 사진으로 다시 요청하면 저장된 기록을 돌려준다. 실패했고 아직 확정하지 않은 기록만 AI를 다시 부른다.
- 낙과율은 확정한 개수로 백엔드가 계산한다(소수 첫째 자리 반올림). 과실이 하나도 없으면 null이다. 5주 평균, 피해율, 환산면적은 계산하지 않는다.
- 조사대장의 `fruitCounts` 와 `/ai/document` 의 `checklist_results` 에는 확정값만 싣는다. 같은 나무를 여러 번 확정했으면 마지막에 만든 기록만 쓴다. 웹이 조사 결과의 `checklistResults` 에 같은 개수를 다시 넣을 필요는 없다.

| 잘못된 요청 | 응답 |
|---|---|
| 조사가 진행 중이 아님 | 409 `INSPECTION_NOT_IN_PROGRESS` |
| 같은 사진을 두 번 씀 | 400 `DUPLICATE_EVIDENCE` |
| 농민 사진이거나 다른 나무·다른 사건에 쓴 사진 | 400 `INVALID_INSPECTION_EVIDENCE` |
| 신고서에 없는 피해 항목 | 400 `INVALID_DAMAGE_ITEM` |
| 없는 사진이나 이 사건에 없는 카운트 | 404 `NOT_FOUND` |

## 7. AI Service 계약

필드 단위 계약은 AI 저장소의 [docs/api-contract.md](https://github.com/morebig-tomorrow/jaehae-ieum-ai/blob/main/docs/api-contract.md) (v0.9, 과실 카운트는 v0.10 초안)가 기준이다. Review는 Backend A, 조사 계획과 조사대장은 Backend B가 연동한다. 이 섹션은 백엔드가 알아야 할 요약이다. 둘이 다르면 AI 저장소 문서를 따르고 이 섹션을 고친다.

| API | 실행 시점 / 우선순위 | 요청 | result 주요 필드 | next_action |
|---|---|---|---|---|
| POST /ai/review | 신고서 AI 검토, 재검토 / P0 | `report`, `observation`(최초 관찰, 현재 사진 전부), `required_subjects` | photos[](사진별 status SUITABLE / RETAKE, issues[], message, findings[], reused), observed_damage[], consistency, satisfied_evidence[], missing_evidence[], guidance[], farmer_message, review_items[] | RETAKE_PHOTOS / REQUEST_MORE_EVIDENCE / READY_TO_SUBMIT |
| POST /ai/plan | 최초 신고 확정 / P0 | `report`, `observations[]`(최초 관찰만), `review_result`, waiting_days, admin_urgent | history_summary, checklist[](item_id C-01~C-04 공통, S-01~ 사례별), complexity(LOW / MEDIUM / HIGH), estimated_minutes(참고용, 백엔드는 쓰지 않는다), priority_reasons[] | READY_FOR_ALLOCATION |
| POST /ai/document | 현장조사 완료 / P0 | `document_type=INSPECTION_REGISTER`, `report`, `observations[]`(최초 관찰만), `inspection` | 의견 문장, 미확인 항목, 근거 ID만. 아래 문서 필드 매핑 섹션 참고 | AWAIT_OFFICER_REVIEW |
| POST /ai/fruit-count | 현장조사 표본 나무 촬영 / P1, AI 쪽 구현 전 | `count_id`, `report_id`, `damage_item_no`, `sample`(zone_no, tree_no), `facility_name`, `growth_stage`, `photos[]`(앞·뒤·바닥 세 장) | photos[](사진별 status, 개수, occlusion), fallen_count, attached_count, fallen_rate, counter(engine, version), notes[] | CONFIRM_MEASUREMENT / RETAKE_PHOTOS |

- `guidance[].target` 은 `missing_evidence[].type` 과 같은 촬영 대상 코드이며, 피해 항목 번호도 함께 비교한다. 다시 찍을 사진만 있는 대상은 `missing_evidence` 에 없다.
- 중복 방지 키는 `REVIEW:v09` 로 시작한다. v0.8 이하 결과는 이력에만 남기고 재사용하지 않는다. 조사 계획에는 `photos[]` 가 있고 대체된 사진을 쓰지 않은 검토 결과만 보낸다.
- 필수 입력 누락은 백엔드가 코드로 검사한다. `/ai/review` 결과에 `missing_fields` 는 없다.
- 응답의 모든 `evidence_ids` 에는 요청에 있던 ID만 담긴다.

Review, Inspection/Planning, Document는 논리 역할이다. 공통 LLM 클라이언트와 JSON 스키마를 공유하는 함수로 구현한다. 재관찰 안내는 AI가 아니라 백엔드의 고정 일정으로 만든다. LangGraph는 핵심 흐름이 연결된 뒤에만 선택 적용한다.

### 공통 응답

```json
{
  "success": true,
  "report_id": "JEJU-2026-0001",
  "result": {},
  "next_action": "READY_TO_SUBMIT",
  "errors": [],
  "mode": "live"
}
```

- `next_action` 은 항상 값이 있다. AI가 실패하면 `MANUAL_INPUT` 이다. 백엔드는 AIAnalysis.nextAction에 저장한다.
- `errors` 는 `{code, message, field}` 배열이다. `message` 는 화면에 보여줘도 되는 한국어 문장이다.
- `mode=live` 응답을 AIAnalysis.source(LIVE)로 기록한다. 이전 고정 응답은 사용자 화면의 분석 결과에서 제외한다.
- AI 실패는 HTTP 200에 `success=false`, 요청 형식 오류는 422로 온다. 백엔드는 둘 다 AIAnalysis를 FAILED로 남기고, 신고 접수·제출을 막지 않는다.

### 백엔드가 보내는 요청

- **ID**: `report_id`, `observation_id`, `evidence_id`, `disaster_event_id` 는 모두 문자열이다. `report_id` 는 업무 번호이고, 확정 전에는 `DRAFT-{id}` 다.
- **ReportInput**: report_id, disaster_event_id, disaster_type(재해 사건 코드), disaster_name, disaster_occurred_at(날짜 `YYYY-MM-DD`), reported_at, region, damage_items[]. 항목 번호는 1~10이고 중복할 수 없다. 각 항목은 facility_name, total_area_m2, reported_quantity(값과 단위)를 갖는다. 신고인 식별자와 주소(`location`)는 보내지 않는다.
- **ObservationInput**: observation_id, observation_type, observed_at, submitted_at, description, symptoms[], evidences[]. 최초 피해물량은 ReportInput.damage_items에 포함한다. 추가 관찰(`FOLLOW_UP`)과 항목별 추정값(`item_estimates`)은 AI 계약에서 빠져 보내지 않는다. 추가 관찰의 추정값은 백엔드가 조사대장에 직접 매핑한다.
- **EvidenceInput**: evidence_id, image_url, captured_at, subject, source, damage_item_no, photo_analysis.
- **이전 사진 분석 재사용**: 가장 최근 `COMPLETED` 검토의 `result.photos[]` 에서 `evidence_id` 와 `subject` 가 지금 사진과 같은 항목을 `photo_analysis` 로 그대로 보내고 `image_url` 은 생략한다. 짝이 없는 사진만 `image_url` 을 보낸다.
- **required_subjects**: 재해 유형별 촬영 대상. 웹 `disaster-forms.ts` 의 `photoDefaults` 와 같은 값·순서이며 한쪽을 바꾸면 함께 바꾼다. `STRONG_WIND` 는 DAMAGE_ZONE, WHOLE_TREE, FIELD_OVERVIEW. `FLOODING`, `HEAVY_RAIN` 은 DAMAGE_ZONE, FIELD_OVERVIEW, CLOSE_UP. 그 밖은 CLOSE_UP, WHOLE_TREE, FIELD_OVERVIEW.
- **사진 전달**: `image_url` 에 data URL(`data:image/jpeg;base64,...`)을 넣는다. 사진이 로컬 디스크에 있고 배포 위치와 서비스 간 인증이 정해지지 않아서다. Object Storage가 정해지면 서명 URL을 다시 검토한다. 요청 크기를 줄이려고 업로드는 JPEG·PNG만 받는다.
- **시간 제한**: 백엔드 호출 제한(`jaehae.ai.timeout`)은 100초다. AI 쪽 `AGENT_TIMEOUT_SECONDS`(기본 90초)보다 길게 둔다.

### 보완 요청 조회와 검토

- 보완 요청서는 새로 만들지 않는다. 이미 저장된 보완 요청만 조회하고 검토 상태를 바꿀 수 있다. 응답의 `analysisId`와 `observationId`로 기존 타임라인 항목과 연결할 수 있다.
- `document`에는 만들 당시의 신고 정보, 최초·추가 관찰 기록, `aiOpinion`과 `aiSource`가 담겨 있다.
- 담당자가 검토 상태를 저장하면 `reviewedAt`을 기록한다. 동일 상태로 재시도하면 기존 검토 시각을 유지한다.

### 문서 필드 매핑 (`/ai/document`, Backend B 확인)

AI는 의견 문장, 미확인 항목, 근거 ID, 안내 문구만 돌려준다. 나머지는 Backend B가 원본과 조사 기록으로 템플릿에 직접 매핑한다.

| document_type | AI가 돌려주는 것 | Backend B가 매핑하는 것 |
|---|---|---|
| INSPECTION_REGISTER (조사대장) | opinion[](현장 확인 / 사진 관찰 / 농민 신고 구분), unconfirmed_items[], evidence_ids[], disclaimer | 신고 정보(신고 번호, 신고인, 주소, 작물, 재해 유형·발생일, 경작 면적), 농가 추정 면적, 현장 실측 면적, 체크리스트 결과, 조사자·조사일 |

- 조사 결과 등록의 `itemResults[]`에는 `damageItemNo`, `inspectedQuantity`(value, unit), `evidenceIds`를 담는다. 체크리스트는 `measuredUnit`과 `damageItemNo`를 지원한다. 피해 항목이 있으면 조사 계획은 항목별 `C-03-NN`과 `MEASUREMENT`를 사용한다.
- 보고서 스냅샷의 신고 피해물량, 후속 추정량, 현장 실측량을 각각 보존한다. 이전 단일 면적 필드는 기존 화면과 기록 조회에 사용하고 AI에는 피해 항목 형식으로 보낸다.
- 과실 카운트 확정값은 나무마다 낙과 수(바닥 사진)와 착과 수(앞·뒤 사진) 두 항목으로 `checklist_results` 에 덧붙인다. `item_id` 는 `FC-{id}-FALLEN`, `FC-{id}-ATTACHED`, 단위는 `개` 다. `memo` 에 사진 카운트 보조인지 직접 입력인지 적는다.
- 문서 버전 관리와 담당자 검토·수정·확정은 Backend B가 한다.

조사팀 배치(Allocation)는 AI Service가 아니라 백엔드의 결정적 규칙으로 실행한다.
