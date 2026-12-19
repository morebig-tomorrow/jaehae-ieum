package com.example.jaehaeieum.report;

/**
 * 재관찰 진행 상태. 값 목록은 아직 팀이 정하지 않아 최소한만 둔다 (open-decisions.md 4번).
 */
public enum MonitoringStatus {
    /** 최초 신고 확정 전 */
    NOT_STARTED,
    /** 기본 재관찰 일정이 등록되어 추가 관찰을 받는 중 */
    MONITORING
}
