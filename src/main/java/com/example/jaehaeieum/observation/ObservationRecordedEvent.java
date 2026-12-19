package com.example.jaehaeieum.observation;

/**
 * 추가 관찰이 등록되었을 때 발행한다. Backend B는 조사 계획·배정에 "변경 필요" 표시를 남긴다.
 * 확정 배정을 자동으로 바꾸지 않는다. afterDeadline이면 공식 보완 접수 여부는 담당자가 검토한다.
 */
public record ObservationRecordedEvent(Long reportId, Long observationId, boolean afterDeadline) {
}
