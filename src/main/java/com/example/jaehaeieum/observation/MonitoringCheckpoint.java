package com.example.jaehaeieum.observation;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * 규칙 기반 재관찰 일정. 실제 알림 대신 시연 시계 날짜와 비교해 안내한다.
 */
@Entity
@Table(name = "monitoring_checkpoint", uniqueConstraints = @UniqueConstraint(columnNames = {"reportId", "dayNumber"}))
public class MonitoringCheckpoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long reportId;

    /** 신고 확정일을 1일 차로 센 일차 */
    @Column(nullable = false)
    private int dayNumber;

    @Column(nullable = false)
    private LocalDate dueDate;

    @Column(nullable = false, length = 500)
    private String tasks;

    /** 이 일정에 맞춰 들어온 관찰. 없으면 아직 기록되지 않은 일정이다. */
    private Long observationId;

    protected MonitoringCheckpoint() {
    }

    public MonitoringCheckpoint(Long reportId, int dayNumber, LocalDate dueDate, String tasks) {
        this.reportId = reportId;
        this.dayNumber = dayNumber;
        this.dueDate = dueDate;
        this.tasks = tasks;
    }

    public void fulfill(Long observationId) {
        this.observationId = observationId;
    }

    public CheckpointState stateOn(LocalDate today) {
        if (observationId != null) return CheckpointState.RECORDED;
        return today.isBefore(dueDate) ? CheckpointState.UPCOMING : CheckpointState.DUE;
    }

    public Long getId() {
        return id;
    }

    public Long getReportId() {
        return reportId;
    }

    public int getDayNumber() {
        return dayNumber;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public String getTasks() {
        return tasks;
    }

    public Long getObservationId() {
        return observationId;
    }

    public enum CheckpointState {
        /** 아직 날짜가 되지 않음 */
        UPCOMING,
        /** 날짜가 되었지만 관찰이 없음. 화면에서 재관찰을 안내한다 */
        DUE,
        /** 관찰이 기록됨 */
        RECORDED
    }
}
