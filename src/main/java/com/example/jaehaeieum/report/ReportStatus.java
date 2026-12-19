package com.example.jaehaeieum.report;

import java.util.Map;
import java.util.Set;

/**
 * 신고 처리 상태. 재관찰 상태(MonitoringStatus)와 보완 검토 상태와는 따로 움직인다.
 * CONFIRMED는 담당자가 기록을 확인했다는 뜻이며 공식 재해 인정이 아니다.
 */
public enum ReportStatus {
    DRAFT,
    SUBMITTED,
    ASSIGNED,
    IN_PROGRESS,
    INSPECTED,
    CONFIRMED;

    private static final Map<ReportStatus, Set<ReportStatus>> NEXT = Map.of(
            DRAFT, Set.of(SUBMITTED),
            SUBMITTED, Set.of(ASSIGNED),
            ASSIGNED, Set.of(IN_PROGRESS),
            IN_PROGRESS, Set.of(INSPECTED),
            INSPECTED, Set.of(CONFIRMED),
            CONFIRMED, Set.of());

    public boolean canMoveTo(ReportStatus target) {
        return NEXT.get(this).contains(target);
    }
}
