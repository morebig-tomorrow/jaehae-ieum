package com.example.jaehaeieum.allocation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.example.jaehaeieum.observation.ObservationRecordedEvent;

@Entity
@Table(name = "assignments", uniqueConstraints = @UniqueConstraint(columnNames = {"allocation_id", "report_id"}))
class Assignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "allocation_id", nullable = false)
    private Allocation allocation;

    @Column(nullable = false)
    private Long reportId;

    @Column(nullable = false)
    private Long teamId;

    @Column(nullable = false)
    private String region;

    @Column(nullable = false)
    private int estimatedMinutes;

    @Column(nullable = false)
    private int visitOrder;

    private Long changeObservationId;

    @Column(nullable = false)
    private boolean afterDeadline;

    protected Assignment() {
    }

    Assignment(Allocation allocation, AllocationRules.Visit visit) {
        this.allocation = allocation;
        reportId = visit.candidate().reportId();
        teamId = visit.teamId();
        region = visit.candidate().region();
        estimatedMinutes = visit.candidate().estimatedMinutes();
        visitOrder = visit.visitOrder();
    }

    String region() {
        return region;
    }

    Summary summary() {
        return new Summary(reportId, teamId, estimatedMinutes, visitOrder, changeObservationId, afterDeadline);
    }

    void markChange(ObservationRecordedEvent event) {
        if (changeObservationId == null || event.observationId() > changeObservationId) {
            changeObservationId = event.observationId();
        }
        afterDeadline |= event.afterDeadline();
    }

    record Summary(Long reportId, Long teamId, int estimatedMinutes, int visitOrder,
            Long changeObservationId, boolean afterDeadline) {
    }
}
