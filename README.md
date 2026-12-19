# 재해이음 (JAEHAE IEUM)

AI 기반 농업재해 피해 추적 및 현장조사 업무 지원 플랫폼. 팀 More Big Tomorrow의 해커톤 MVP다.

농업재해는 신고 시점에 피해가 모두 드러나지 않는다. 시간이 지나며 피해가 커지거나 뒤늦게 확인되고, 신고가 몰리면 적은 인력이 현장조사와 문서 작성을 함께 감당해야 한다. 재해이음은 최초 신고부터 추가 관찰, 증거 검토, 조사 인력 배치, 현장 확인, 조사대장 초안까지를 하나의 사건(Report)으로 잇는다.

> AI는 증거 분석과 업무를 돕는다. 공식 접수, 재해 인정, 피해율 확정, 지원금 결정은 담당 기관의 권한이며 이 시스템은 그것을 대신하지 않는다. MVP는 공식 행정망에 신고하지 않는 모의 시스템이다.

## 핵심 가치

| 사용자 | 해결 목표 |
|---|---|
| 농민 | 표준 양식으로 신고하고, 부족한 증거를 안내받고, 최초 신고 이후의 추가 피해를 같은 사건에 기록 |
| 행정 관리자 | 기존 신고와 연결된 보완 자료를 검토하고, 조사 수요와 가용 인력에 맞춰 배치를 결정 |
| 현장조사 공무원 | 확인 항목을 체크하고 측정값과 증거를 입력하면 조사대장 초안을 받음 |

- **Proactive**: AI가 부족한 증거와 추가로 확인할 사항을 먼저 안내한다.
- **Continuous**: 최초 신고 원본을 보존한 채 시점별 자료를 이어 붙인다.
- **Evidence-based**: 조사 계획과 보고서의 각 내용을 실제 증거 ID에 연결한다.

## 시스템 아키텍처

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/architecture-dark.png">
  <img alt="재해이음 시스템 아키텍처" src="docs/images/architecture.png">
</picture>

- 공통 Backend(Spring Boot 모듈형 모놀리스)가 사건, 관찰, 사진, 상태를 관리한다.
- AI Service(FastAPI)는 이벤트별 데이터를 받아 구조화된 JSON 결과를 돌려준다. 5개 Agent는 논리 역할이며 함수 3~4개로 구현한다.
- 조사팀 배치(Allocation)는 LLM이 아니라 백엔드의 결정적 규칙으로 실행한다.
- PostgreSQL, Object Storage, LLM 종류는 기본 제안이며 아직 확정 전이다.

다이어그램 원본은 [docs/diagrams/architecture.html](docs/diagrams/architecture.html)이며 stack-diagram으로 만들었다.

## 서비스 흐름

1. 농민이 피해 사진을 올리면 웹이 등록 농지 정보와 AI 사진 관찰을 한 신고 초안에 보여준다.
2. AI가 사진에서 관찰되는 손상과 부족한 증거, 촬영 방법을 안내한다. 사진이 부족하거나 AI가 실패해도 신고는 막지 않는다.
3. 농민이 초안을 검토하고 제출하면 공무원 신고 목록에 표시되며 원본과 초기 증거가 고정된다. 확인하지 못한 피해 면적은 비워 둘 수 있다.
4. 재관찰 안내에 따라 같은 사건에 추가 관찰과 사진을 기록한다.
5. AI가 이전·현재 사진을 비교하고, 비교할 수 없으면 그렇다고 표시한다. 필요하면 보완 요청서 초안을 만든다.
6. 관리자가 타임라인과 보완 자료를 검토하고 조사팀 배치안을 승인한다.
7. 조사자가 맞춤 체크리스트와 직접 측정한 값을 입력한다.
8. 농가 추정값과 현장 확인값을 구분한 조사대장 초안을 만들고 담당자가 검토한다.

## Agent 구성

| Agent | 실행 시점 | 하는 일 | 우선순위 |
|---|---|---|---|
| Report Review | 신고서 AI 검토 | 관찰 현상, 사진 품질, 누락 증빙, 촬영 안내 | P0 |
| Temporal Evidence | 추가 사진·관찰 제출 | 신규·지속 관찰, 비교 가능성(SAME / DIFFERENT / UNKNOWN), 불확실성 | P0 |
| Inspection / Planning | 신고 접수, 자료 갱신 | 조사 체크리스트, 복잡도, 예상 시간, 우선 사유 | P0 |
| Document | 보완 권장, 현장조사 완료 | 보완 요청서, 조사대장 초안, 근거 ID | P0 |
| Monitoring | 최초 신고 확정 | 재관찰 항목과 일정 | P1 (P0는 규칙 기반) |

## 기술 스택

| 영역 | 구성 | 상태 |
|---|---|---|
| Backend | Spring Boot 4.2.1, Java 21, Gradle Kotlin DSL | 확정 |
| AI Service | FastAPI, Pydantic 스키마 검증 | 기본 제안 |
| DB | PostgreSQL | 기본 제안 |
| 파일 저장 | Object Storage | 기본 제안 |
| LLM | 멀티모달(Vision) LLM | 미정 |

## 모듈과 담당

```text
src/main/java/com/example/jaehaeieum/
├── disaster/      # A  재해 유형, 발생일, 신고 기간
├── report/        # A  신고 초안, 제출, 원본 보존
├── observation/   # A  최초·추가 관찰, 타임라인
├── evidence/      # A  사진 업로드, 메타데이터
├── analysis/      # A  AI 분석 결과와 이력
├── supplement/    # B  보완 자료 검토
├── allocation/    # B  조사팀 배치와 승인
├── inspection/    # B  조사 계획, 체크리스트, 측정값
├── document/      # B  조사대장 초안과 버전
├── ai/            # 공통 AI Client
└── global/        # 공통 설정, 예외, 응답
```

| 담당 | 범위 |
|---|---|
| Backend A | 피해 신고·추적. 농민 화면과 시연용 날짜 진행 UI |
| Backend B | 행정·현장조사. 관리자 대시보드, 현장조사 화면, 배포 |
| AI 엔지니어 | 공통 AI 계약과 Agent 구현 |
| 기획·디자인 | 화면 설계와 발표 시각화 |

상세 API, 데이터 계약, 상태 전이는 [ARCHITECTURE.md](ARCHITECTURE.md), 기술 스택과 규약은 [TECH.md](TECH.md)를 기준으로 한다.

## 시연 시나리오

노지감귤 우박 피해 **가상 사례** 하나로 전 과정을 보여준다.

| 날짜 | 내용 |
|---|---|
| 12/06 | 서귀포시 남원읍 우박 발생 |
| 12/07 | 최초 신고. 경작 3,300㎡ 중 농민 추정 피해 1,000㎡, 사진 2장 |
| 12/09 | 3일 차 재관찰. 기존 상처 재확인 |
| 12/11 | 5일 차 추가 피해. 변색·부패 의심·낙과, 농민 추정 1,800㎡, 사진 3장 |
| 12/13 | 현장조사. 실제 피해 규모와 재해 관련성 확인 |

조사 배치는 가상 36건, 6팀을 가정한 시뮬레이션으로 보여준다. 표에 나오는 수치는 모두 가상 사례이거나 시뮬레이션 값이며 실측값이 아니다.

## 실행

JDK 21과 실행 중인 Docker가 필요하다. `bootRun` 이 PostgreSQL 컨테이너를 함께 띄운다. 자세한 내용은 [TECH.md](TECH.md)를 본다.

```bash
./gradlew bootRun
```

```bash
./gradlew test
```

## 협업 규칙

- 브랜치: GitHub Flow. `main` 에서 `feat/...`, `fix/...`, `docs/...` 브랜치를 만들고 Pull Request로 merge한다. [.claude/rules/branch-strategy.md](.claude/rules/branch-strategy.md)
- 커밋 메시지: 한국어 Conventional Commits. [.claude/rules/commit-convention.md](.claude/rules/commit-convention.md)
- 공통 계약(데이터, API, AI 응답)을 바꿀 때는 먼저 팀에 공유한다.
