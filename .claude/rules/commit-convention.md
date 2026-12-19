# 커밋 메시지 규칙

커밋 메시지는 항상 한국어로 작성한다. Conventional Commits 형식을 따르되 설명은 자연스러운 한국어로 쓴다.

## 형식

```text
<type>: <짧고 명확한 한글 요약>

- <핵심 변경 1>
- <핵심 변경 2>
- <핵심 변경 3>
```

- type: `feat`, `fix`, `chore`, `docs`, `refactor`, `test`, `perf`, `style` 등.
- 제목은 1줄, 72자 이내의 명령형 문장으로 쓰고 마침표를 붙이지 않는다.
- 제목 다음에 빈 줄 1개를 둔다.
- 본문은 3~5줄의 불릿 목록으로 핵심만 요약한다. 각 줄은 간결한 한글 문장이다.
- 긴 설명, 세부 구현 코드, 장황한 표현은 넣지 않는다.
- 고유명과 기술명(API, Controller, Repository 등)은 영문 그대로 둔다.

## 선택 줄

본문 뒤 마지막 줄에 필요한 것만 붙인다.

- 브레이킹 체인지가 있으면 `BREAKING CHANGE: <내용>`
- 관련 이슈나 티켓이 있으면 `Refs: <번호|URL>`

## 예시

```text
feat: 안테나 로그 API에 createdFrom, createdTo 필터 추가

- API 계층 및 Repository 쿼리에 날짜 필터 로직 추가
- Service/Controller에 createdFrom, createdTo 파라미터 반영
- OpenAPI 스펙에 신규 쿼리 파라미터 문서화
- JPA 쿼리 predicate로 날짜 조건 처리 보완
```

## 커밋 메시지를 만들어 달라는 요청을 받았을 때

- 결과로 커밋 메시지 텍스트만 출력한다. 설명, 서문, 코드블록을 붙이지 않는다.
- Diff가 너무 작거나 의미가 불분명하면 그 이유를 간결한 한국어로 설명하고, 더 적절한 커밋 단위를 제안한다.
