# AGENTS.md — 재해이음 (JAEHAE IEUM)

## 1. 프로젝트 개요

- 팀: More Big Tomorrow
- 서비스: AI 기반 농업재해 피해 추적 및 현장조사 업무 지원 플랫폼
- 목표: 최초 피해 신고, 추가 관찰, 증거 검토, 현장조사 및 조사대장 초안을 하나의 사건(Report)으로 연결한다.
- 팀 구성: 백엔드 A 1명(박경덕), 백엔드 B 1명, AI 엔지니어 1명, 기획·디자인 1명.
- 우선순위: 해커톤 MVP의 종단 간 시연 완성도 > 검증 가능성 > 추가 기능.
- 개발 기간: 잔여 1일, 9~10시간 목표. 프론트엔드 전담 인력이 없으므로 화면도 백엔드 A/B가 디자인에 맞춰 나눠 구현한다.
- 기준 문서: 「제주 농업재해 피해 추적 및 현장조사 AX 구현 보고서」(2026년 12월). 이 파일과 보고서가 어긋나면 팀에 알리고 이 파일을 갱신한다.

AI는 증거 분석 및 업무를 지원한다. 공식 접수, 재해 인정, 피해율 확정, 지원금 결정은 담당 기관의 권한이며 MVP는 이를 대신하지 않는다.

## 2. 개발 원칙

- 기존 저장소 및 확정된 기술 스택을 우선한다. 현재 저장소는 Spring Boot 4.2.1, Java 21, Gradle Kotlin DSL 이고 base package는 `com.example.jaehaeieum` 이다. 나머지 구성은 PostgreSQL, FastAPI AI Service, Object Storage를 기본 제안으로 사용한다.
- 현재 `build.gradle.kts` 에는 `spring-boot-starter` 만 있다. web, JPA, DB 드라이버, 검증 의존성은 추가할 때 팀에 공유한다.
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

**화면:** 농민 신고 양식, 사진 업로드, AI 검토 결과와 촬영 안내, 추가 피해 기록, 시연용 날짜 진행(3일·5일 차) UI.

#### 담당 API

모든 경로는 공통 API prefix를 제외한 상대 경로다. Prefix는 팀의 기존 설정을 따른다.

| Method | Path | 설명 |
|---|---|---|
| POST | /reports | 신고 초안과 초기 관찰 생성 |
| GET | /reports/{id} | 신고 상세 조회 |
| PATCH | /reports/{id} | 제출 전 초안 수정 |
| POST | /reports/{id}/review | 신고서 및 사진 AI 검토 (재검토 버튼도 같은 API) |
| POST | /reports/{id}/submit | 최초 신고 확정 및 기본 재관찰 일정 등록 |
| POST | /evidences | 사진 업로드 및 식별자 반환 |
| POST | /reports/{id}/observations | 추가 관찰 기록 등록 |
| GET | /reports/{id}/timeline | 관찰, 사진, 분석, 보완 이력 조회 |
| POST | /observations/{id}/analyze | 이전·현재 증거 비교 분석. 보완이 권장되면 B의 보완 요청 생성 인터페이스 호출 |

#### AI 연동

- Report Review: POST /ai/review
- Temporal Evidence: POST /ai/temporal
- Monitoring: P0에서는 규칙 기반 고정 재관찰 가이드 및 시연 날짜 진행으로 구현. POST /ai/monitor는 P1.

#### 구현 규칙

- 필수 입력 누락(missing_fields)은 AI가 아니라 백엔드 코드로 검증한다. AI 검토는 사진 관찰과 증거 품질을 맡는다.
- AI 검토 결과는 피해 인정 확률 같은 수치 대신 증거 충족 항목과 부족 항목으로 표시한다.
- 추가 촬영이 불가능하면 보완 불가 사유를 기록하고 제출할 수 있어야 한다. AI 장애나 사진 부족이 접수 자체를 막지 않는다.
- 최초 제출 시 신고서 원본과 초기 증거를 확정한다. 이후 자료는 같은 report_id에 Observation을 추가한다. initialDamageAreaM2(시연값 1,000㎡)는 변경하지 않는다.
- 추가 피해 기록 시 재해·농지 정보는 기존 사건에서 자동 연결하고, 관찰 날짜·사진·증상·추정 면적만 입력받는다.
- 기본 재관찰 일정은 감귤 우박 기준으로 3일 차(기존 과실 상태 확인)와 5일 차(동일 농지 전경, 추가 증상 확인)를 등록한다. 실제 스케줄러와 알림은 만들지 않는다.
- DisasterEvent.reportingDeadline 이후 들어온 추가 관찰도 저장한다. 다만 기한 후 자료임을 표시하고, 공식 보완 접수 여부는 담당자 검토로 넘긴다.
- 새 관찰이 등록되면 B의 조사 계획과 배정에 "변경 필요" 표시를 요청한다. 확정된 배정을 직접 바꾸지 않는다.
- 유의미한 변화가 없으면 분석 기록만 저장하고 보완 요청을 만들지 않는다.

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

**화면 및 운영:** 관리자 대시보드(최초 신고와 AI 검토, 전체 피해 이력, 보완 요청 상태, 권역별 배정), 현장조사 화면(맞춤 체크리스트, 측정값, 현장 사진), 배포.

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
- Document: POST /ai/document (보완 요청서 초안, 피해조사대장 초안)

#### 구현 규칙

- 조사 계획은 피해 규모와 조사 복잡도를 구분한다. 심각도 추정만으로 우선순위를 정하지 않는다.
- 예상 조사시간은 가정값으로 LOW 30분, MEDIUM 60분, HIGH 90분을 쓰고 관리자가 조정할 수 있다.
- 배치는 LLM이 아니라 백엔드의 결정적 규칙으로 실행한다. 입력은 미배정 사건, 권역, 예상 조사시간, 대기일, 팀별 가용시간과 허용 권역이다. 승인된 긴급 건과 오래 대기한 건을 먼저 고려하고, 권역별로 묶어 가용시간을 넘지 않게 배정하며, 미배정 건도 함께 표시한다.
- 관리자가 배정을 승인하면 팀별 방문 목록과 예상 소요시간을 저장한다.
- 새 자료가 들어오면 새 계획을 제안하고 변경 사유를 보여준다. 확정 배정의 재계산은 관리자 승인 뒤에만 적용한다.
- 조사대장은 신고 정보와 조사자 확인 수치를 템플릿에 직접 매핑한다. AI는 조사 의견 문장만 만들고 근거 증거 ID를 연결한다. 담당자가 초안을 검토·수정한 뒤 조사를 완료한다.
- 조사대장은 보고요령 별지 제4호 농가별 농업피해 조사대장을 참고한 축약형이다. 법적 확인·날인과 최종 피해판정은 범위 밖이다.

#### 완료 조건

- 담당자는 최초 신고와 추가 관찰 이력을 구분해 확인할 수 있다.
- 보완 자료를 승인·보류·추가확인 상태로 관리할 수 있다.
- 현장 체크리스트에 조사자의 확인 결과 및 실제 측정값을 등록할 수 있다.
- 조사대장 초안은 농가 추정값과 조사자 확인값을 구별한다.
- 조사대장에는 근거 증거 ID와 버전을 남긴다.
- 배치안은 가용 시간 및 권역 제약을 위반하지 않고, 미배정 건을 표시하며, 관리자 승인 전 자동 확정하지 않는다.

## 4. 권장 패키지 구조

기존 프로젝트 base package 아래에 다음 구조를 적용한다. 이미 존재하는 패키지 구조와 네이밍을 우선한다. 저장소 루트가 곧 백엔드 프로젝트다.

```text
src/main/java/com/example/jaehaeieum/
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
| Report | id, disasterEventId, farmerId, location, cropType, cultivationAreaM2, initialDamageAreaM2, reportedAt, status, monitoringStatus, supplementUnavailableReason(nullable, 보완 불가 사유) | A |
| Observation | id, reportId, observationType, observedAt, submittedAt, description, estimatedDamageAreaM2 | A |
| Evidence | id, observationId 또는 현장조사 참조, storageKey, capturedAt, source | A (조사 사진은 B 협의) |
| AIAnalysis | id, reportId, observationId, agentType, result, evidenceIds, comparedObservationId, createdAt, status | A·B 공통 계약, A 관리 |
| SupplementRequest | id, reportId, observationId, document, reviewStatus | B |
| Team | id, availableMinutes, permittedRegions | B |
| Assignment | id, teamId, reportId, estimatedMinutes, visitOrder, status | B |
| Inspection | id, reportId, checklistResults, inspectedDamageAreaM2, evidenceIds, notes | B |
| Document | id, inspectionId, reportId, version, content, createdAt | B |

구현보고서의 데이터 표는 요약본이다. 보고서와 이 표가 다를 때는 이 표를 따른다.

- Evidence는 보고서의 `image_url` 대신 `storageKey` 를 저장하고, 화면용 URL은 조회할 때 만든다.
- AIAnalysis의 `reportId`, `comparedObservationId`, `status` 는 보고서 표에 없지만 시점별 비교 근거 보존에 필요하므로 유지한다.
- Document는 보고서처럼 Inspection의 `document_version` 필드로 합치지 않고 별도 엔티티로 버전을 관리한다.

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
- 새 관찰이 등록되면 A는 B가 제공하는 인터페이스로 조사 계획·배정에 "변경 필요" 표시를 요청한다. B는 확정 배정을 자동으로 바꾸지 않는다.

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
- 재시도할 수 있는 생성·제출 API에는 요청 식별자 또는 멱등성 키를 활용한다. 특히 업로드 재시도로 Observation이 중복 생성되지 않게 한다.
- 현장조사 이후 새 피해 자료가 들어오면 담당자 재검토 필요 표시를 남긴다. 표현 방식은 미결 사항 섹션을 따른다.

### 추가 피해 처리 정책

신고 기한은 보고요령 제7조에 따라 재난 종료 후 원칙적으로 10일 이내다. 신고 기한과 행정기관의 정밀조사 시점은 구분한다. MVP는 공식 행정망에 신고하지 않는 모의 시스템이다.

| 상황 | 시스템 처리 |
|---|---|
| 최초 신고 기한 내 | 최초 신고를 먼저 제출하고, 추가 증거는 동일 사건에 연결 |
| 기한 후 추가 피해 | 관찰 기록은 보존하되 공식 보완 접수 여부는 담당자 검토 |
| 최초 조사 이후 피해 확대 | 추가 확인·재조사 검토 요청. 조사 결과는 자동으로 수정하지 않음 |

## 7. AI Service 연동 계약

AI 엔지니어와 다음 인터페이스를 먼저 확정한다.

| API | 실행 시점 / 우선순위 | Input | result 주요 필드 |
|---|---|---|---|
| POST /ai/review | 신고서 AI 검토, 재검토 버튼 / P0 | 신고서 + 증거 사진 | missing_fields, observed_damage(evidence_id 포함), evidence_quality(GOOD / POOR / UNKNOWN), consistency, missing_evidence, guidance, review_items |
| POST /ai/temporal | 추가 사진·관찰 제출 / P0 | 같은 report_id의 최초·후속 관찰과 사진, 관찰 시각, 농지 위치, 촬영 대상, 신고 내용 | new_observations, persistent_observations, comparability(SAME / DIFFERENT / UNKNOWN), evidence_ids, uncertainty, review_items, supplement_recommended |
| POST /ai/plan | 신고 접수, 자료 갱신, 현장조사 준비 / P0 | 최초 신고, 사전검토, 비교 결과, 전체 타임라인 | checklist, complexity(LOW / MEDIUM / HIGH), estimated_minutes, priority_reason(근거 ID 포함) |
| POST /ai/document | 보완 권장, 현장조사 완료 / P0 | 보완 자료 또는 조사 기록 | 문서 필드, 조사 의견 초안, 근거 ID |
| POST /ai/monitor | 최초 신고 확정 / P1 | 신고, 재해·작물, observed_damage, 최근 관찰 | monitoring_required, reason, checkpoints[{day, tasks}] |

5개 Agent는 논리 역할이다. 독립 서비스가 아니라 공통 LLM 클라이언트와 JSON 스키마를 공유하는 함수 3~4개로 구현한다. Monitoring은 Review에 합치고, Inspection/Planning과 Document는 코드를 재사용한다. LangGraph는 핵심 흐름이 연결된 뒤에만 선택 적용한다.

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

- Agent별 result는 AI 엔지니어와 합의한 JSON Schema로 검증한다. AI Service는 Pydantic으로 검증하고, 스키마 오류나 시간 초과 시 백엔드는 수동 입력으로 돌아간다.
- 백엔드와 AI 엔지니어는 같은 Mock 응답으로 병렬 개발한다.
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
- [ ] A: 규칙 기반 재관찰 안내와 시연용 날짜 진행
- [ ] B: 보완 요청서 초안 및 검토 상태 관리
- [ ] B: 조사팀 배치 추천·승인 (규칙 기반, 시연 8단계에 필요)
- [ ] B: 조사대장 초안 생성
- [ ] 공통: 1개 사건의 종단 간 연동 및 데모 검증

알림은 날짜 진행 버튼으로 시뮬레이션한다. 실제 문자, 보험 연계, NDMS 연계, 피해율 자동 판정은 MVP에서 제외한다.

일정이 밀리면 Monitoring은 규칙 기반으로만 처리한다. 최초·추가 사진 비교에서 조사대장으로 이어지는 흐름은 줄이지 않는다.

### P1 — P0 완료 후

- [ ] A: LLM 기반 Monitoring(POST /ai/monitor), 실제 스케줄러와 알림
- [ ] B: 좌표 기반 방문 경로 최적화
- [ ] B: 통계 대시보드 및 PDF 내보내기

### P2 — 해커톤 이후

- 실제 문자/푸시 알림, NDMS 및 보험 시스템 연계
- 품목 및 재해 종류 확장
- 전문 모델 학습, 실제 행정기관 실증

## 9. 테스트 및 시연 기준

핵심 시연은 노지감귤 우박 피해 가상 사례 하나를 사용한다. 신고인은 가상 인물이며, 재해 발생일 2026-12-06, 서귀포시 남원읍, 경작 면적 3,300㎡이다.

| 단계 | 화면에서 보여줄 결과 |
|---|---|
| 1. 최초 신고 작성 | 12/07 남원읍 노지감귤 우박, 3,300㎡ 경작 중 1,000㎡ 신고(농민 추정), 초기 사진 2장 |
| 2. AI 검토 | 과피 상처 관찰, 전경·범위 확인 부족 및 촬영 가이드 표시 |
| 3. 신고 확정 | 증거 보강(또는 보완 불가 사유 기록) 후 JEJU-2026-0001 생성 |
| 4. 날짜 진행 | 3일 차(12/09) 재관찰, 5일 차 추가 피해 확인 안내 |
| 5. 추가 제출 | 12/11 사진 3장, 변색·부패 의심·낙과, 농민 추정 1,800㎡ |
| 6. AI 비교·보완 | 새 관찰 현상, 불확실성, 근거 사진 및 보완 요청서 초안 |
| 7. 관리자 검토 | 타임라인으로 최초 신고·추가 피해·보완 상태 확인 |
| 8. 조사 인력 배치 | 가상 36건을 6팀(팀당 6건)에 권역별 수요·시간 기반 추천 후 승인. 균등 배치 30건 대비 추천 배치 36건 |
| 9. 현장조사 (12/13) | 맞춤 체크리스트, 측정값·사진 등록, 확인 불가 기록 |
| 10. 보고서 생성 | 농민 추정값과 현장 확인값을 구별한 조사대장 초안 및 담당자 확인 |

배치 비교표의 수치는 조사 난이도 동일과 권역 간 지원 가능을 가정한 시뮬레이션이며 실제 인력 절감 수치가 아니다.

필수 검증:

- 최초 1,000m², 후속 추정 1,800m² 등 시연용 값이 별도로 보존된다.
- AI 장애 시에도 신고 저장이 가능하다.
- 사진 비교가 불가능한 경우 피해 증가율을 추정하지 않는다.
- 중복 요청 시 관찰/문서가 의도치 않게 반복 생성되지 않는다.
- 보고서 초안에 확인되지 않은 수치를 만들어내지 않는다.
- 배치안은 각 팀의 가용 시간 및 권역 제약을 만족하고 미배정 건을 표시한다.
- 사진 부족이나 비교 불가 시 AI가 추가 확인을 안내하되 최초 신고를 막지 않는다.
- 보고서 수치와 문장은 관찰·현장 근거와 연결되고 담당자가 수정할 수 있다.
- 가상 사례, 시뮬레이션 수치 및 실측 평가를 명확하게 구분한다.

성과 지표: 가상 배치 전후 당일 처리 건수와 미배정 건수, 조사대장 작성 소요시간, 보완 자료 확인 소요시간. 실측하지 않은 수치는 시뮬레이션으로 표시한다.

## 10. 병렬 개발 운영

개발을 시작하기 전에 두 백엔드 개발자와 AI 엔지니어가 먼저 다음을 합의한다.

1. ERD, ID 타입, 상태 ENUM, DB 마이그레이션 담당자
2. API 경로, 요청·응답 DTO, 오류 응답, 권한 처리
3. AI 요청·응답과 공통 Mock 데이터
4. 이미지 저장·조회 방식 및 개인정보 처리
5. 동일 사건을 대상으로 한 시연용 데이터

Backend A와 Backend B는 담당 도메인 기준으로 작업을 나눈다. 공통 모듈 변경은 사전에 공유한다. 각 도메인 소유자가 해당 화면까지 구현하고, 기획·디자인 담당자와 UI를 맞춘다.

| 담당 | 책임 및 산출물 |
|---|---|
| 백엔드 A | 농민 양식·사진 업로드·신고 API, 사건/Observation DB 설계, 타임라인 및 AI 연결, 날짜 진행 UI |
| 백엔드 B | 팀·배정 규칙, 관리자 대시보드와 현장조사 UI, 조사·문서 저장, 배포 |
| AI 엔지니어 | 공통 AI 계약과 Mock, Report Review, Temporal Evidence, Inspection/Planning, Document, Monitoring 기본 가이드 |
| 기획·디자인 | 농민 신고·보강·재관찰 UI, 관리자 타임라인·배치, 현장 체크 화면, 발표 시각화 |

### 당일 시간 계획 (9~10시간 목표)

| 시간 | AI 엔지니어 | 백엔드·디자인 |
|---|---|---|
| 0~1h | 공통 스키마, Mock, LLM API 테스트 | DB 및 API 계약, 화면 흐름 |
| 1~3h | 신고 검토 및 증거 보강 | 신고 및 업로드 UI, 사건 저장 |
| 3~5h | 시점별 증거 비교, 보완 초안 | 추가 관찰, 타임라인, 배치 도구 |
| 5~7h | 계획·체크리스트·보고서 생성 | 배치 승인 및 조사 화면 |
| 7~8h | 이벤트 연결, 오류·UNKNOWN 처리 | 전체 시연 연동 |
| 8~10h | 통합 테스트, 시연 리허설 | 배포, 버그 수정, 발표 |

모델 학습, RAG, 실제 알림, 별도 Agent 서버, 경로 최적화는 필수 범위에서 제외한다.

작업 완료 시에는 변경 파일, 추가·수정된 API, 실제 실행한 테스트, 미완료 사항 및 다음 담당자가 필요한 내용을 요약한다.

## 11. 미결 사항

구현보고서만으로 정해지지 않아 개발 시작 0~1h 구간에서 팀이 정해야 하는 항목이다. 정해지면 이 섹션에서 지우고 해당 섹션에 반영한다.

1. **Report ID 형식**: `JEJU-2026-0001` 은 문자열 업무 번호다. 내부 PK(Long)와 업무 번호 컬럼을 나눌지, 업무 번호를 PK로 쓸지 정한다. 제안은 분리.
2. **재관찰 일차 계산 기준**: 보고서는 신고일(12/07)을 1일 차로 세지만 "3일·5일 경과 버튼"이라는 표현도 쓴다. 기준일(신고일 또는 재해일)과 1일 차부터 셀지 정한다.
3. **조사 이후 재검토 표시**: 현장조사 뒤 새 피해가 들어왔을 때의 상태를 ReportStatus에 넣을지 별도 플래그로 둘지 정한다. 제안은 ReportStatus 밖의 별도 플래그.
4. **monitoringStatus 값**: 보고서와 이 파일 모두 enum 값을 정의하지 않았다.
5. **A와 B 사이 인터페이스**: SupplementRequest 생성, 계획·배정 "변경 필요" 표시, Report 상태 전이 메서드의 시그니처를 정한다.
6. **기한 후 자료 표시 방식**: Observation에 플래그로 저장할지, submittedAt과 reportingDeadline으로 조회 시 계산할지 정한다.
7. **법령·보도 인용 확인**: 보고요령 제7조(10일), 제9조(정밀조사 20일), 제10조와 별지 서식, 농식품부 2026.12.7 보도자료, 서귀포시 2026.12.13 보도는 원문 대조 전이다. 발표 자료에 쓰기 전에 확인한다.
