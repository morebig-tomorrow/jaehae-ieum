package com.example.jaehaeieum.inspection;

import com.example.jaehaeieum.ai.AiSource;
import jakarta.persistence.*;

@Entity
public class InspectionPlan {
    @Id
    Long reportId;

    @Version
    Long version;

    long throughObservationId;
    /** 복잡도별 기본 시간. 면적 추가 시간은 읽을 때 더한다. */
    @Column(name = "estimated_minutes")
    int baseMinutes;
    Integer adjustedMinutes;

    @Column(columnDefinition = "text", nullable = false)
    String result;

    @Enumerated(EnumType.STRING)
    AiSource source;

    String analysisError;

    protected InspectionPlan() {
    }

    InspectionPlan(Long reportId) {
        this.reportId = reportId;
    }
}
