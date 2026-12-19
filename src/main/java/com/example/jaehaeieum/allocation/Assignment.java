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

import org.hibernate.annotations.ColumnDefault;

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

    /** 직전 방문지에서 오는 시간. 그날 첫 방문이면 0. 이 값이 생기기 전의 배정도 0으로 남는다. */
    @Column(nullable = false)
    @ColumnDefault("0")
    private int travelMinutes;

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
        travelMinutes = visit.travelMinutes();
    }

    String region() {
        return region;
    }

    Summary summary() {
        return new Summary(reportId, teamId, estimatedMinutes, travelMinutes, visitOrder, changeObservationId, afterDeadline);
    }

    void markChange(ObservationRecordedEvent event) {
        if (changeObservationId == null || event.observationId() > changeObservationId) {
            changeObservationId = event.observationId();
        }
        afterDeadline |= event.afterDeadline();
    }

    record Summary(Long reportId, Long teamId, int estimatedMinutes, int travelMinutes, int visitOrder,
            Long changeObservationId, boolean afterDeadline) {
    }
}
