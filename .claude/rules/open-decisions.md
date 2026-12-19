# 미결 사항

구현보고서만으로 정해지지 않아 팀이 정해야 하는 항목이다. 이 항목에 닿는 코드를 짜기 전에 여기부터 확인한다. 정해지면 이 목록에서 지우고 ARCHITECTURE.md나 TECH.md의 해당 섹션에 반영한다.

"A 임시 구현"은 Backend A가 작업을 막지 않으려고 제안안대로 먼저 구현한 것이다. 팀이 다르게 정하면 A가 고친다.

1. **Report ID 형식**: `JEJU-2026-0001` 은 문자열 업무 번호다. 내부 PK(Long)와 업무 번호 컬럼을 나눌지, 업무 번호를 PK로 쓸지 정한다. 제안은 분리. A 임시 구현: Long PK와 `reportNumber` 를 분리하고, 확정 때 `JEJU-{연도}-{4자리}` 를 붙인다.
2. **재관찰 일차 계산 기준**: 보고서는 신고일(12/07)을 1일 차로 세지만 "3일·5일 경과 버튼"이라는 표현도 쓴다. 기준일(신고일 또는 재해일)과 1일 차부터 셀지 정한다. A 임시 구현: 신고 확정일이 1일 차(12/07 확정이면 3일 차 12/09, 5일 차 12/11).
3. **조사 이후 재검토 표시**: 현장조사 뒤 새 피해가 들어왔을 때의 상태를 ReportStatus에 넣을지 별도 플래그로 둘지 정한다. 제안은 ReportStatus 밖의 별도 플래그.
4. **monitoringStatus 값**: enum 값이 정의되지 않았다. A 임시 구현: `NOT_STARTED`, `MONITORING` 두 값만 둔다.
5. **A와 B 사이 인터페이스**: SupplementRequest 생성, 계획·배정 "변경 필요" 표시, Report 상태 전이 메서드의 시그니처를 정한다. 보완 요청서 초안(`/ai/document`)을 누가 부를지도 정한다. A 임시 구현: A가 Spring 이벤트 3개를 발행하고 B가 받아 처리한다. 보완 요청서 초안은 B가 부른다. 상태 전이는 `ReportService.changeStatus`. 자세한 내용은 ARCHITECTURE.md의 "A가 B에 제공하는 것" 섹션.
6. **기한 후 자료 표시 방식**: Observation에 플래그로 저장할지, submittedAt과 reportingDeadline으로 조회할 때 계산할지 정한다. A 임시 구현: 제출 때 `afterDeadline` 플래그로 저장.
7. **스키마 규약**: ID 타입, JSON 필드 표기(snake_case 또는 camelCase), nullable, 외래키·유니크 제약, DB 마이그레이션 담당자. A 임시 구현: Long ID, 앱 API는 camelCase와 AI API는 snake_case, 모듈 사이 외래키 없음, `ddl-auto=update`.
8. **API 공통 규약**: 공통 prefix, 오류 응답 형식, 권한 처리, 멱등성 키 전달 방식. A 임시 구현: `/api`, ProblemDetail + `code`, 권한 검사 없음, `Idempotency-Key` 헤더.
9. **미정 기술**: LLM 종류, Object Storage 제품(지금은 로컬 디스크 저장), 화면 구현 방식, 앱이 읽는 환경 변수 이름(A 임시 이름은 TECH.md의 설정과 비밀값 섹션).
11. **AI 요청 형식과 사진 전달**: 백엔드가 `/ai/review`, `/ai/temporal` 에 보내는 필드와, AI Service가 사진 파일을 받는 방법(URL, base64, 공유 저장소). A 임시 형식은 ARCHITECTURE.md의 AI Service 계약 섹션.
10. **법령·보도 인용 확인**: 보고요령 제7조(10일), 제9조(정밀조사 20일), 제10조와 별지 서식, 농식품부 2026.12.7 보도자료, 서귀포시 2026.12.13 보도는 원문 대조 전이다. 발표 자료에 쓰기 전에 확인한다.
