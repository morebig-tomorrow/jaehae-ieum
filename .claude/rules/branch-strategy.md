# 브랜치 규칙

GitHub Flow를 따른다. `develop` 브랜치는 두지 않는다.

## 흐름

1. 작업을 시작할 때 최신 `main` 에서 기능 브랜치를 만든다.
2. 기능 브랜치에서 커밋하고 원격에 push한다.
3. `main` 을 대상으로 Pull Request를 열고 리뷰를 받는다.
4. 리뷰가 끝나면 `main` 에 merge하고 기능 브랜치를 삭제한다.

- `main` 에 직접 커밋하거나 push하지 않는다. 지금 `main` 에 있다면 먼저 브랜치를 만든다.
- `main` 은 언제든 시연·배포할 수 있는 상태로 유지한다.
- 브랜치는 작게, 짧게 유지한다. 오래 열어 두면 다른 담당자와 충돌이 커진다.

## 브랜치 이름

`<type>/<짧은-설명>` 형식을 쓴다. type은 커밋 메시지 규칙(commit-convention.md)과 같은 값을 쓴다.

| type | 용도 | 예시 |
|---|---|---|
| feat | 새 기능 | `feat/report-submit` |
| fix | 버그 수정 | `fix/evidence-upload-retry` |
| refactor | 동작 변화 없는 구조 개선 | `refactor/ai-client` |
| docs | 문서 | `docs/agents-md-update` |
| chore | 빌드, 설정, 의존성 | `chore/add-jpa-dependency` |
| test | 테스트 | `test/observation-timeline` |

- 설명 부분은 영문 소문자와 하이픈(kebab-case)으로 짧게 쓴다.
- 공백, 한글, 대문자, 밑줄은 쓰지 않는다.
