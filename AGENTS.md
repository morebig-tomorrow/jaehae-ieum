# AGENTS.md — 재해이음 (JAEHAE IEUM)

## 1. 프로젝트 개요

- 팀: More Big Tomorrow
- 서비스: AI 기반 농업재해 피해 추적 및 현장조사 업무 지원 플랫폼
- 목표: 최초 피해 신고, 추가 관찰, 증거 검토, 현장조사 및 조사대장 초안을 하나의 사건(Report)으로 연결한다.
- 팀 구성: 백엔드 A 1명(박경덕), 백엔드 B 1명, AI 엔지니어 1명, 기획·디자인 1명.
- 우선순위: 해커톤 MVP의 종단 간 시연 완성도 > 검증 가능성 > 추가 기능.

AI는 증거 분석 및 업무를 지원한다. 공식 접수, 재해 인정, 피해율 확정, 지원금 결정은 담당 기관의 권한이며 MVP는 이를 대신하지 않는다.

## 2. 개발 원칙

- 기존 저장소 및 확정된 기술 스택을 우선한다. 새로운 프로젝트라면 Spring Boot 기반 모듈형 모놀리스, PostgreSQL, FastAPI AI Service, Object Storage를 기본 제안으로 사용한다.
- 기능별 모듈을 구분하되 백엔드는 하나의 애플리케이션으로 유지한다.
- 과도한 추상화, 신규 프레임워크, 별도의 마이크로서비스, 복잡한 Agent orchestration은 MVP에 추가하지 않는다.
- 작업 전 현재 브랜치, 코드 구조, API 명세, DB 마이그레이션 및 담당 범위를 확인한다.
- 타 담당자의 작업이나 공통 계약을 변경해야 한다면 먼저 팀에 알리고 합의한다.
- 다른 담당자의 변경을 덮어쓰거나 디렉터리를 대규모로 재구성하지 않는다.
- 명령어, 테스트 실행 및 구현 상태는 실제 저장소를 기준으로 보고한다. 실행하지 않은 테스트를 통과했다고 표시하지 않는다.

## 3. 담당 영역

### Backend A — 피해 신고·추적 (박경덕)

**책임:** 농업인의 피해 신고부터 추가 관찰 및 AI 분석 결과까지 관리한다.

| 모듈 | 책임 |
|---|---|
| disaster | 재해 유형, 발생일, 신고 기간 |
| report | 초기 신고 초안, 제출, 최초 신고 원본 보존, 신고 상세 조회 |
| observation | 최초 및 추가 관찰 기록, 피해 타임라인 |
| evidence | 증거 사진 업로드 및 메타데이터 관리 |
| analysis | AI 검토 결과, 시점별 비교 결과 및 분석 이력 |

#### 담당 API

모든 경로는 공통 API prefix를 제외한 상대 경로다. Prefix는 팀의 기존 설정을 따른다.

| Method | Path | 설명 |
|---|---|---|
| POST | /reports | 신고 초안과 초기 관찰 생성 |
| GET | /reports/{id} | 신고 상세 조회 |
| PATCH | /reports/{id} | 제출 전 초안 수정 |
| POST | /reports/{id}/review | 신고서 및 사진 AI 검토 |
| POST | /reports/{id}/submit | 최초 신고 확정 |
| POST | /evidences | 사진 업로드 및 식별자 반환 |
| POST | /reports/{id}/observations | 추가 관찰 기록 등록 |
| GET | /reports/{id}/timeline | 관찰, 사진, 분석, 보완 이력 조회 |
| POST | /observations/{id}/analyze | 이전·현재 증거 비교 분석 |

#### AI 연동

- Report Review: POST /ai/review
- Temporal Evidence: POST /ai/temporal
- Monitoring: P0에서는 고정 재관찰 가이드 및 시연 날짜 진행으로 구현. POST /ai/monitor는 선택 사항.

#### 완료 조건

- 최초 신고 제출 후 해당 시점 원본이 변경되지 않는다.
- 추가 관찰은 동일 report_id에 새 Observation으로 저장된다.
- 촬영 시각과 제출 시각을 별도로 관리한다.
- AI 실패 시에도 신고 및 관찰 자료를 저장할 수 있다.
- 시점별 AI 분석은 사용한 증거 ID, 비교 대상 관찰 ID, 생성 시각을 보존한다.
- Backend B가 신고 상세 및 타임라인 데이터를 조회할 수 있다.

### Backend B — 행정·현장조사

**책임:** 신고 자료를 기반으로 담당자 검토, 조사 계획, 조사 완료 및 조사대장 초안을 관리한다.

| 모듈 | 책임 |
|---|---|
| supplement | 보완 자료 검토 상태 및 검토 기록 |
| allocation | 조사팀, 가용 시간, 배정 제약 및 승인 |
| inspection | 조사 계획, 체크리스트, 현장 확인 및 실제 측정값 |
| document | 조사대장 초안 생성 및 버전 관리 |

관리자 신고 목록은 Report의 공개 조회 기능을 활용하여 구현한다. Report의 내부 영속성 구조를 독자적으로 변경하거나 복제하지 않는다.

#### 담당 API

| Method | Path | 설명 |
|---|---|---|
| GET | /reports | 관리자 신고 목록 조회 |
| PATCH | /supplements/{id} | 보완 자료 검토 상태 변경 |
| GET | /reports/{id}/inspection-plan | 최신 조사 계획 조회 |
| GET | /teams | 조사팀 조회 |
| POST | /allocations | 조사팀 배치안 생성 |
| POST | /allocations/{id}/confirm | 배치 승인 |
| POST | /reports/{id}/inspections | 현장조사 결과 등록 |
| POST | /reports/{id}/documents | 조사대장 초안 생성 |
| GET | /reports/{id}/documents | 조사대장 및 버전 조회 |

#### AI 연동

- Inspection / Planning: POST /ai/plan
- Document: POST /ai/document

#### 완료 조건

- 담당자는 최초 신고와 추가 관찰 이력을 구분해 확인할 수 있다.
- 보완 자료를 승인·보류·추가확인 상태로 관리할 수 있다.
- 현장 체크리스트에 조사자의 확인 결과 및 실제 측정값을 등록할 수 있다.
- 조사대장 초안은 농가 추정값과 조사자 확인값을 구별한다.
- 조사대장에는 근거 증거 ID와 버전을 남긴다.
- 배치 기능을 구현하는 경우 가용 시간 및 권역 제약을 위반하지 않고 관리자 승인 전 자동 확정하지 않는다.

## 4. 권장 패키지 구조

기존 프로젝트 base package 아래에 다음 구조를 적용한다. 이미 존재하는 패키지 구조와 네이밍을 우선한다.

```text
backend/
└── src/main/java/<base-package>/
    ├── disaster/      # A
    ├── report/        # A (관리자 목록 조회는 B와 협의)
    ├── observation/   # A
    ├── evidence/      # A
    ├── analysis/      # A
    ├── supplement/    # B
    ├── allocation/    # B
    ├── inspection/    # B
    ├── document/      # B
    ├── ai/            # 공통 AI Client
    └── global/        # 공통 설정, 예외, 응답
```

각 모듈은 필요에 따라 controller, service, repository, entity, dto를 구성한다. 단순 모듈에 불필요한 계층을 강제하지 않는다.

## 5. 공통 데이터 계약 및 소유권

| 객체 | 필수 데이터 | 담당 |
|---|---|---|
| DisasterEvent | id, disasterType, occurredAt, reportingDeadline | A |
| Report | id, disasterEventId, farmerId, location, cropType, cultivationAreaM2, initialDamageAreaM2, reportedAt, status, monitoringStatus | A |
| Observation | id, reportId, observationType, observedAt, submittedAt, description, estimatedDamageAreaM2 | A |
| Evidence | id, observationId 또는 현장조사 참조, storageKey, capturedAt, source | A (조사 사진은 B 협의) |
| AIAnalysis | id, reportId, observationId, agentType, result, evidenceIds, comparedObservationId, createdAt, status | A·B 공통 계약, A 관리 |
| SupplementRequest | id, reportId, observationId, document, reviewStatus | B |
| Team | id, availableMinutes, permittedRegions | B |
| Assignment | id, teamId, reportId, estimatedMinutes, visitOrder, status | B |
| Inspection | id, reportId, checklistResults, inspectedDamageAreaM2, evidenceIds, notes | B |
| Document | id, inspectionId, reportId, version, content, createdAt | B |

### 도메인 연결 규칙

- DisasterEvent 1 : N Report
- Report 1 : N Observation
- Observation 1 : N Evidence
- Report 1 : N SupplementRequest / Assignment / Inspection
- Inspection 1 : N Document
- report_id를 전 구간의 공통 사건 식별자로 사용한다.
- 실제 스키마의 ID 타입, snake_case/camelCase 변환, nullable 필드, 외래키 및 유니크 제약은 작업 시작 시 함께 확정한다.
- 서로 다른 모듈의 테이블을 직접 수정하는 대신 담당 서비스 또는 합의된 인터페이스를 사용한다.
- Report의 상태 갱신은 A가 소유한 서비스의 전이 메서드를 B가 호출하도록 한다.
- 추가 분석 결과가 보완 검토를 요구할 때 A는 B의 SupplementRequest 생성 인터페이스를 호출한다. 기존 자료는 삭제하거나 덮어쓰지 않는다.

## 6. 상태 및 데이터 보존

```text
ReportStatus:
DRAFT -> SUBMITTED -> ASSIGNED -> IN_PROGRESS -> INSPECTED -> CONFIRMED

AnalysisStatus:
PENDING -> PROCESSING -> COMPLETED / FAILED

SupplementReviewStatus:
PENDING -> ACCEPTED / DEFERRED / NEEDS_REVIEW
```

- ReportStatus, monitoringStatus, 보완 검토 상태는 독립적으로 관리한다.
- CONFIRMED는 MVP 내부에서 담당자가 기록을 확인했다는 의미이며 공식 재해 인정이 아니다.
- 최초 신고 확정 후 원본을 직접 수정하지 않는다. 후속 변경은 별도 관찰 및 검토 이력으로 저장한다.
- 확정 배정 이후 새 증거가 들어와도 자동으로 재배정하지 않는다.
- 재조사가 필요한 경우 기존 조사 결과를 보존하고 별도 검토 필요 상태를 기록한다.
- 농가 추정 면적, 현장 측정 면적, 공식 판정은 서로 다른 값이다.
- UNKNOWN 또는 null은 미확인 값이며, 0이나 확정된 값으로 임의 변환하지 않는다.
- 면적은 m² 기준으로 통일하며 음수, 전체 면적 초과 등의 오류를 코드에서 검증한다.
- 재시도할 수 있는 생성·제출 API에는 요청 식별자 또는 멱등성 키를 활용한다.

## 7. AI Service 연동 계약

AI 엔지니어와 다음 인터페이스를 먼저 확정한다.

| API | Input | Output |
|---|---|---|
| POST /ai/review | 신고서 + 증거 사진 | 관찰 현상, 사진 품질, 누락 증빙, 촬영 안내 |
| POST /ai/temporal | 최초·후속 관찰 + 사진 | 신규 관찰, 지속 관찰, 비교 가능성, 불확실성 |
| POST /ai/plan | 신고 및 타임라인 | 조사 체크리스트, 확인 항목, 예상 업무 복잡도 |
| POST /ai/document | 보완 자료 또는 조사 기록 | 문서 필드, 조사 의견 초안, 근거 ID |
| POST /ai/monitor | 신고 및 최근 관찰 | 재관찰 항목 및 일정 (P1) |

공통 AI 응답 형식 제안:

```json
{
  "success": true,
  "report_id": "JEJU-2026-0001",
  "result": {},
  "next_action": null,
  "errors": []
}
```

- Agent별 result는 AI 엔지니어와 합의한 JSON Schema로 검증한다.
- AI는 증거 사진에서 관찰 가능한 현상만 제안한다.
- 서로 다른 작물·구역, 촬영 조건 차이, 비교 근거가 부족한 경우 UNKNOWN 또는 DIFFERENT를 표시한다.
- 사진만으로 피해 면적, 공식 피해율, 인과관계, 지원금 또는 재해 인정 여부를 확정하지 않는다.
- 초기 신고/관찰 저장과 AI 호출 성공 여부를 분리한다.
- 네트워크 타임아웃 및 응답 오류 시 FAILED를 기록하고 수동 입력 또는 재시도를 제공한다.
- 동일 분석의 중복 실행을 방지하고 이전 결과를 최신 증거에 대한 결과처럼 표시하지 않는다.
- 공통 AI Client를 재사용한다. API 키 및 URL은 환경 변수로 관리하며 소스에 하드코딩하지 않는다.
- AI 입력에는 불필요한 이름, 주민등록번호 등 민감정보를 제거한다.
- 실제 호출과 Mock 응답을 명확히 구분한다.

## 8. MVP 범위

### P0 — 필수

- [ ] A: 최초 신고 및 사진 업로드
- [ ] A: AI 신고·증거 사전검토
- [ ] A: 추가 피해 기록 및 타임라인
- [ ] A: 이전·현재 사진 비교와 비교 불가 안내
- [ ] B: 관리자 신고 목록·상세 조회 및 보완 검토
- [ ] B: 현장조사 체크리스트 및 측정값 입력
- [ ] B: 조사대장 초안 생성
- [ ] 공통: 1개 사건의 종단 간 연동 및 데모 검증

### P1 — P0 완료 후

- [ ] B: 조사팀 배치 추천·승인
- [ ] B: 통계 대시보드 및 PDF 내보내기
- [ ] A: 재관찰 일정 및 알림 관리 고도화

### P2 — 해커톤 이후

- 실제 문자/푸시 알림, NDMS 및 보험 시스템 연계
- 공간 기반 방문 경로 최적화
- 품목 및 재해 종류 확장
- 전문 모델 학습, 실제 행정기관 실증

## 9. 테스트 및 시연 기준

핵심 시연은 노지감귤 우박 피해 가상 사례 하나를 사용한다.

1. 신고 초안 및 초기 사진을 등록한다.
2. AI가 관찰 가능한 손상과 증거 부족 항목을 안내한다.
3. 최초 신고를 확정하고 원본을 보존한다.
4. 시연 날짜를 진행한 뒤 추가 사진과 농가 추정 피해 면적을 기록한다.
5. AI가 신규 관찰과 비교 불가 여부를 표시한다.
6. 관리자가 타임라인과 보완 자료를 검토한다.
7. 조사자가 체크리스트와 직접 측정한 결과를 등록한다.
8. 조사대장 초안을 생성하고 담당자가 검토한다.

필수 검증:

- 최초 1,000m², 후속 추정 1,800m² 등 시연용 값이 별도로 보존된다.
- AI 장애 시에도 신고 저장이 가능하다.
- 사진 비교가 불가능한 경우 피해 증가율을 추정하지 않는다.
- 중복 요청 시 관찰/문서가 의도치 않게 반복 생성되지 않는다.
- 보고서 초안에 확인되지 않은 수치를 만들어내지 않는다.
- 배치를 구현한 경우 각 팀의 가용 시간 및 권역 제약을 만족한다.
- 가상 사례, 시뮬레이션 수치 및 실측 평가를 명확하게 구분한다.

## 10. 병렬 개발 운영

개발을 시작하기 전에 두 백엔드 개발자와 AI 엔지니어가 먼저 다음을 합의한다.

1. ERD, ID 타입, 상태 ENUM, DB 마이그레이션 담당자
2. API 경로, 요청·응답 DTO, 오류 응답, 권한 처리
3. AI 요청·응답과 공통 Mock 데이터
4. 이미지 저장·조회 방식 및 개인정보 처리
5. 동일 사건을 대상으로 한 시연용 데이터

Backend A와 Backend B는 담당 도메인 기준으로 작업을 나눈다. 공통 모듈 변경은 사전에 공유한다. 백엔드와 화면 간 통합 담당자는 각 도메인 소유자가 맡고, 기획·디자인 담당자와 UI를 맞춘다.

작업 완료 시에는 변경 파일, 추가·수정된 API, 실제 실행한 테스트, 미완료 사항 및 다음 담당자가 필요한 내용을 요약한다.
