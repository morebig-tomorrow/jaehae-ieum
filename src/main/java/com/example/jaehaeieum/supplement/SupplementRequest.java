package com.example.jaehaeieum.supplement;

import java.time.OffsetDateTime;

import com.example.jaehaeieum.global.clock.DemoClock;

import tools.jackson.databind.ObjectMapper;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "supplement_requests")
class SupplementRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long reportId;

    @Column(nullable = false)
    private Long observationId;

    @Column(nullable = false, unique = true)
    private Long analysisId;

    @Column(nullable = false, columnDefinition = "text")
    private String document;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SupplementReviewStatus reviewStatus;

    @Column(nullable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime reviewedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    protected SupplementRequest() {
    }

    void review(SupplementReviewStatus status, OffsetDateTime now) {
        if (reviewStatus != status) {
            reviewStatus = status;
            reviewedAt = now;
        }
    }

    SupplementResponse toResponse(ObjectMapper mapper) {
        return new SupplementResponse(id, reportId, observationId, analysisId, reviewStatus,
                mapper.readTree(document), DemoClock.toKst(createdAt), DemoClock.toKst(reviewedAt));
    }
}
