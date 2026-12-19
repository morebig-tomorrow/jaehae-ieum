package com.example.jaehaeieum.analysis;

/**
 * 시점 비교 결과 보완 검토가 권장될 때 발행한다. Backend B가 받아 보완 요청서 초안(/ai/document)과
 * SupplementRequest(PENDING)를 만든다. 유의미한 변화가 없으면 발행하지 않는다.
 * 트랜잭션 안에서 발행하므로 받는 쪽은 @TransactionalEventListener(AFTER_COMMIT)를 권장한다.
 */
public record SupplementRecommendedEvent(Long reportId, Long observationId, Long analysisId) {
}
