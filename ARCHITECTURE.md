# ARCHITECTURE

재해이음의 구성 요소, 모듈 경계, 데이터 계약, 상태 전이, API, AI 연동 계약을 정리한다. 기술 선택과 실행 방법은 [TECH.md](TECH.md), 팀이 아직 정하지 않은 항목은 [.claude/rules/open-decisions.md](.claude/rules/open-decisions.md)를 본다.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/architecture-dark.png">
  <img alt="재해이음 시스템 아키텍처" src="docs/images/architecture.png">
</picture>

## 1. 구성 요소

| 구성 요소 | 역할 |
|---|---|
| 농민 모바일 웹 | 최초 신고, 사진 업로드, AI 검토 결과 확인, 추가 피해 기록 |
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
├── analysis/      # A  AI 검토·비교 결과와 이력
├── supplement/    # B  보완 자료 검토 상태와 기록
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
- 추가 분석 결과가 보완 검토를 요구하면 A가 B의 SupplementRequest 생성 인터페이스를 호출한다.
- 새 관찰이 등록되면 A가 B의 인터페이스로 조사 계획·배정에 "변경 필요" 표시를 요청한다. B는 확정 배정을 자동으로 바꾸지 않는다.

### A가 B에 제공하는 것 (A 임시 구현, 팀 확인 필요)

B 모듈이 아직 없어서 A는 B의 인터페이스를 직접 부르지 않고 Spring 이벤트를 발행한다. B는 `@TransactionalEventListener(AFTER_COMMIT)` 와 새 트랜잭션으로 받는 것을 권장한다.

| 이벤트 | 발행 시점 | B가 할 일 |
|---|---|---|
| `report.ReportSubmittedEvent(reportId, reportNumber)` | 최초 신고 확정 | 조사 계획 생성(`/ai/plan`) |
| `observation.ObservationRecordedEvent(reportId, observationId, afterDeadline)` | 추가 관찰 등록 | 조사 계획·배정에 "변경 필요" 표시. afterDeadline이면 공식 보완 접수 여부 검토 |
| `analysis.SupplementRecommendedEvent(reportId, observationId, analysisId)` | 시점 비교 결과 보완 권장 | 보완 요청서 초안(`/ai/document`)과 SupplementRequest(PENDING) 생성 |

호출해서 쓰는 공개 메서드:

- `ReportService.changeStatus(reportId, target)`: 배정, 현장조사, 담당자 확인 때의 상태 전이. 정해진 순서가 아니면 409.
- `ReportService.findSummaries(status)`: 관리자 신고 목록용 조회. status가 null이면 전체.
- `TimelineService.timeline(reportId)`: 관찰, 사진, AI 분석, 재관찰 일정. 보완 이력은 B 모듈이 생기면 더한다.

## 3. 데이터 계약

| 객체 | 필수 데이터 | 담당 |
|---|---|---|
| DisasterEvent | id, disasterType, name, occurredAt, reportingDeadline | A |
| Report | id, reportNumber(확정 때 부여), disasterEventId, farmerId, location, region(권역), cropType, cultivationAreaM2, initialDamageAreaM2, reportedAt, status, monitoringStatus, supplementUnavailableReason(nullable, 보완 불가 사유) | A |
| Observation | id, reportId, observationType(INITIAL / FOLLOW_UP), observedAt, submittedAt, description, estimatedDamageAreaM2, afterDeadline | A |
| MonitoringCheckpoint | id, reportId, dayNumber, dueDate, tasks, observationId(기록되면 연결) | A |
| Evidence | id, observationId 또는 현장조사 참조, storageKey, originalFilename, contentType, capturedAt, uploadedAt, source(FARMER / INSPECTOR) | A (조사 사진은 B 협의) |
| AIAnalysis | id, reportId, observationId, agentType, status, source(MOCK / LIVE), result, errorMessage, evidenceIds, comparedObservationId, createdAt, completedAt | A·B 공통 계약, A 관리 |
| SupplementRequest | id, reportId, observationId, document, reviewStatus | B |
| Team | id, availableMinutes, permittedRegions | B |
| Assignment | id, teamId, reportId, estimatedMinutes, visitOrder, status | B |
| Inspection | id, reportId, checklistResults, inspectedDamageAreaM2, evidenceIds, notes | B |
| Document | id, inspectionId, reportId, version, content, createdAt | B |

### 관계

```text
DisasterEvent 1 ── N Report
Report        1 ── N Observation
Report        1 ── N MonitoringCheckpoint
Observation   1 ── N Evidence
Report        1 ── N SupplementRequest / Assignment / Inspection
Inspection    1 ── N Document
```

### 구현보고서와 다른 점

구현보고서의 데이터 표는 요약본이다. 둘이 다르면 이 문서를 따른다.

- Evidence는 `image_url` 대신 `storageKey` 를 저장하고, 화면용 URL은 조회할 때 만든다.
- AIAnalysis의 `reportId`, `comparedObservationId`, `status` 는 시점별 비교 근거를 남기기 위해 유지한다.
- Document는 Inspection의 필드로 합치지 않고 별도 엔티티로 버전을 관리한다.

A 모듈의 구현 기준(팀 확인 필요):

- ID는 Long 자동 증가. 업무 번호 `JEJU-{연도}-{4자리}` 는 Report.reportNumber에 따로 둔다.
- 최초 피해 면적은 Report.initialDamageAreaM2 하나에만 둔다. 최초 Observation의 estimatedDamageAreaM2는 비워 두고, 응답에서는 Report 값을 보여준다.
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

1. `POST /reports`: 초안과 초기 Observation 생성. `POST /evidences` 로 사진을 올리고 식별자를 받는다.
2. `POST /reports/{id}/review`: 필수 입력은 백엔드가 검증하고, 사진은 `/ai/review` 가 분석한다. 결과는 AIAnalysis로 저장한다.
3. 필요하면 사진을 더 올리고 재검토한다. 보완이 불가능하면 사유를 기록한다.
4. `POST /reports/{id}/submit`: 원본과 초기 증거를 확정하고 기본 재관찰 일정(3일 차, 5일 차)을 등록한다.

AI 호출이 실패해도 1, 3, 4는 진행된다.

### 추가 관찰과 비교

1. `POST /reports/{id}/observations`: 같은 사건에 새 Observation을 추가한다. 재해·농지 정보는 기존 사건에서 가져온다.
2. `POST /observations/{id}/analyze`: 이전·현재 증거를 `/ai/temporal` 로 비교하고, 비교 대상 관찰 ID와 사용한 증거 ID를 함께 저장한다.
3. 보완이 권장되면 `/ai/document` 로 보완 요청서 초안을 만들고 SupplementRequest를 PENDING으로 생성한다.
4. 조사 계획·배정에 "변경 필요" 표시를 남긴다.

### 조사와 문서

1. `GET /reports/{id}/inspection-plan`: `/ai/plan` 이 만든 최신 계획과 체크리스트를 조회한다.
2. `POST /allocations` 로 배치안을 만들고, 관리자가 `POST /allocations/{id}/confirm` 으로 승인한다.
3. `POST /reports/{id}/inspections`: 체크 결과, 측정 면적, 현장 사진을 등록한다.
4. `POST /reports/{id}/documents`: 조사대장 초안을 만들고 버전을 저장한다. 담당자가 검토·수정한다.

## 6. API 목록

경로는 공통 prefix를 뺀 상대 경로다. A 모듈은 `/api` 를 prefix로 쓴다 (팀 확인 필요). 구현 상태의 "구현"은 A 브랜치 기준이다.

| Method | Path | 설명 | 담당 | 구현 |
|---|---|---|---|---|
| POST | /reports | 신고 초안과 초기 관찰 생성. `Idempotency-Key` 헤더 지원 | A | 구현 |
| GET | /reports/{id} | 신고 상세(최초 관찰, 사진, 최근 AI 검토, 빠진 필수 입력) | A | 구현 |
| PATCH | /reports/{id} | 제출 전 초안 수정. 확정 후에는 409 | A | 구현 |
| POST | /reports/{id}/review | 신고서·사진 AI 검토. 재검토도 같은 API. 입력이 같으면 이전 결과 반환 | A | 구현 |
| POST | /reports/{id}/submit | 최초 신고 확정, 업무 번호 부여, 기본 재관찰 일정 등록. 사진이 없으면 보완 불가 사유 필수 | A | 구현 |
| POST | /evidences | 사진 업로드(multipart: file, capturedAt, source), 식별자 반환. `Idempotency-Key` 지원 | A | 구현 |
| GET | /evidences/{id} | 사진 메타데이터 | A | 구현 |
| GET | /evidences/{id}/content | 사진 파일 | A | 구현 |
| POST | /reports/{id}/observations | 추가 관찰 등록. `Idempotency-Key` 지원. 기한 후 자료도 저장 | A | 구현 |
| GET | /observations/{id} | 관찰 하나와 사진 | A | 구현 |
| GET | /reports/{id}/timeline | 관찰, 사진, 분석, 재관찰 일정 조회. 보완 이력은 B 모듈 이후 | A | 구현 |
| POST | /observations/{id}/analyze | 바로 이전 관찰과 비교. 보완 권장 시 SupplementRecommendedEvent 발행 | A | 구현 |
| GET | /disasters | 재해 사건 목록 (신고 양식용) | A | 구현 |
| GET | /demo/clock | 시연 시계 현재 시각 | A | 구현 |
| POST | /demo/clock/advance | 시연 날짜 진행 (`{"days": 2}`) | A | 구현 |
| PUT | /demo/clock | 시연 시각 지정 (`{"now": "2026-12-07T09:00:00+09:00"}`) | A | 구현 |
| POST | /demo/clock/reset | 설정한 시작 시각으로 되돌림 | A | 구현 |
| GET | /reports | 관리자 신고 목록 (`ReportService.findSummaries` 사용) | B | - |
| PATCH | /supplements/{id} | 보완 자료 검토 상태 변경 | B | - |
| GET | /reports/{id}/inspection-plan | 최신 조사 계획 조회 | B | - |
| GET | /teams | 조사팀 조회 | B | - |
| POST | /allocations | 조사팀 배치안 생성 | B | - |
| POST | /allocations/{id}/confirm | 배치 승인 | B | - |
| POST | /reports/{id}/inspections | 현장조사 결과 등록 | B | - |
| POST | /reports/{id}/documents | 조사대장 초안 생성 | B | - |
| GET | /reports/{id}/documents | 조사대장과 버전 조회 | B | - |

오류 응답은 RFC 9457 ProblemDetail(`status`, `title`, `detail`)에 업무 오류 코드 `code` 를 더한다. 예: `MISSING_FIELDS`, `INVALID_AREA`, `REPORT_ALREADY_SUBMITTED`, `EVIDENCE_OR_REASON_REQUIRED`, `NOTHING_TO_COMPARE`.

## 7. AI Service 계약

| API | 실행 시점 / 우선순위 | Input | result 주요 필드 |
|---|---|---|---|
| POST /ai/review | 신고서 AI 검토, 재검토 / P0 | 신고서, 증거 사진 | missing_fields, observed_damage(evidence_id 포함), evidence_quality(GOOD / POOR / UNKNOWN), consistency, missing_evidence, guidance, review_items |
| POST /ai/temporal | 추가 사진·관찰 제출 / P0 | 같은 report_id의 최초·후속 관찰과 사진, 관찰 시각, 농지 위치, 촬영 대상, 신고 내용 | new_observations, persistent_observations, comparability(SAME / DIFFERENT / UNKNOWN), evidence_ids, uncertainty, review_items, supplement_recommended |
| POST /ai/plan | 신고 접수, 자료 갱신, 현장조사 준비 / P0 | 최초 신고, 사전검토, 비교 결과, 전체 타임라인 | checklist, complexity(LOW / MEDIUM / HIGH), estimated_minutes, priority_reason(근거 ID 포함) |
| POST /ai/document | 보완 권장, 현장조사 완료 / P0 | 보완 자료 또는 조사 기록 | 문서 필드, 조사 의견 초안, 근거 ID |
| POST /ai/monitor | 최초 신고 확정 / P1 | 신고, 재해·작물, observed_damage, 최근 관찰 | monitoring_required, reason, checkpoints[{day, tasks}] |

5개 Agent는 논리 역할이다. 공통 LLM 클라이언트와 JSON 스키마를 공유하는 함수 3~4개로 구현한다. Monitoring은 Review에 합치고, Inspection/Planning과 Document는 코드를 재사용한다. LangGraph는 핵심 흐름이 연결된 뒤에만 선택 적용한다.

공통 응답 형식:

```json
{
  "success": true,
  "report_id": "JEJU-2026-0001",
  "result": {},
  "next_action": null,
  "errors": []
}
```

조사팀 배치(Allocation)는 AI Service가 아니라 백엔드의 결정적 규칙으로 실행한다.

### 백엔드가 보내는 요청 (A 임시 형식, AI 엔지니어와 확인 필요)

- 공통: `report_id`(업무 번호, 확정 전에는 `DRAFT-{id}`), `report`(disaster_type, disaster_occurred_at, location, region, crop_type, cultivation_area_m2, initial_damage_area_m2, observed_at, description). 신고인 식별자는 보내지 않는다.
- `/ai/review`: 공통 + `evidences[]`(evidence_id, storage_key, url, captured_at).
- `/ai/temporal`: 공통 + `previous_observation`, `current_observation`(observation_id, observation_type, observed_at, description, estimated_damage_area_m2, evidences[]).
- 사진은 `url`(백엔드의 `/api/evidences/{id}/content`)로 전달한다. AI Service가 사진을 어떻게 받을지는 아직 정하지 않았다.
- `jaehae.ai.mode=mock` 이면 `ai/MockAiResponder` 의 고정 응답을 쓰고, 분석의 source가 MOCK으로 남는다.
