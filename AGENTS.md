# AGENTS.md: 재해이음 (JAEHAE IEUM)

AI 기반 농업재해 피해 추적 및 현장조사 업무 지원 플랫폼. 팀 More Big Tomorrow의 해커톤 MVP다. 최초 피해 신고, 추가 관찰, 증거 검토, 현장조사, 조사대장 초안을 하나의 사건(Report)으로 잇는다.

- 우선순위: 종단 간 시연 완성도 > 검증 가능성 > 추가 기능.
- 개발 기간: 잔여 1일, 9~10시간 목표.
- AI는 분석과 업무를 돕는다. 공식 접수, 재해 인정, 피해율 확정, 지원금 결정은 대신하지 않는다.
- 기준 문서: 「제주 농업재해 피해 추적 및 현장조사 AX 구현 보고서」(2026년 12월). 저장소 문서와 어긋나면 팀에 알리고 저장소 문서를 갱신한다.

## 문서 지도

작업과 관련된 문서를 먼저 읽는다.

| 문서 | 내용 |
|---|---|
| [README.md](README.md) | 서비스 개요, 흐름, 시연 시나리오 요약 |
| [ARCHITECTURE.md](ARCHITECTURE.md) | 구성 요소, 모듈 구조, 데이터 계약, 상태 전이, API 목록, AI 연동 계약 |
| [TECH.md](TECH.md) | 기술 스택과 확정 여부, 실행·테스트 명령, 설정, 기술 규약 |
| [.claude/rules/ownership.md](.claude/rules/ownership.md) | Backend A/B 책임, 구현 규칙, 완료 조건, 당일 시간 계획 |
| [.claude/rules/domain-rules.md](.claude/rules/domain-rules.md) | 데이터 보존, 추가 피해 처리 정책, AI 판단의 경계 |
| [.claude/rules/mvp-scope.md](.claude/rules/mvp-scope.md) | P0/P1/P2 범위, 시연 시나리오, 필수 검증 |
| [.claude/rules/open-decisions.md](.claude/rules/open-decisions.md) | 팀이 아직 정하지 않은 항목 |
| [.claude/rules/branch-strategy.md](.claude/rules/branch-strategy.md) | GitHub Flow 브랜치 규칙 |
| [.claude/rules/commit-convention.md](.claude/rules/commit-convention.md) | 한국어 Conventional Commits 규칙 |
| [.claude/rules/docs-maintenance.md](.claude/rules/docs-maintenance.md) | 변경 시 어떤 문서를 확인하고 고칠지, 새 문서를 언제 만들지 |

## 반드시 지킬 것

- 작업 전 현재 브랜치, 코드 구조, API 명세, DB 마이그레이션, 담당 범위를 확인한다.
- 백엔드는 Spring Boot 모듈형 모놀리스 하나로 유지한다. 마이크로서비스, 새 프레임워크, 과도한 추상화, 복잡한 Agent orchestration을 넣지 않는다.
- 다른 담당자의 모듈과 테이블을 직접 고치지 않는다. 공통 계약(데이터, API, AI 응답, 빌드 설정)을 바꿀 때는 먼저 팀에 알리고 합의한다.
- 다른 담당자의 변경을 덮어쓰거나 디렉터리를 대규모로 재구성하지 않는다.
- 최초 신고 원본은 확정 후 수정하지 않는다. 미확인 값을 0이나 확정 값으로 바꾸지 않는다.
- 미결 사항에 닿는 코드는 짐작으로 정하지 말고 팀에 확인한다.
- 변경이 생기면 기존 문서를 먼저 확인해 그 문서를 고친다. 맞는 문서가 없을 때만 새로 만들고 문서 지도에 등록한다. 문서 변경은 코드와 같은 커밋이나 PR에 넣는다.
- 명령, 테스트, 구현 상태는 실제 저장소 기준으로 보고한다. 실행하지 않은 테스트를 통과했다고 하지 않는다.

## 작업 완료 보고

변경 파일, 추가·수정된 API, 고치거나 새로 만든 문서, 실제로 실행한 테스트, 미완료 사항, 다음 담당자에게 필요한 내용을 요약한다.
