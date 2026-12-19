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
    int estimatedMinutes;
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
