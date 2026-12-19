package com.example.jaehaeieum.report;

/**
 * 최초 신고가 확정되었을 때 발행한다. Backend B는 조사 계획(/ai/plan) 생성 등에 쓴다.
 * 트랜잭션 안에서 발행하므로 받는 쪽은 @TransactionalEventListener(AFTER_COMMIT)를 권장한다.
 */
public record ReportSubmittedEvent(Long reportId, String reportNumber) {
}
