package com.example.jaehaeieum.disaster;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "disaster_event")
public class DisasterEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 재해 종류 코드. 예: HAIL */
    @Column(nullable = false, length = 40)
    private String disasterType;

    /** 화면 표시용 이름 */
    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false)
    private OffsetDateTime occurredAt;

    /** 최초 신고 기한. 이후 들어온 관찰은 저장하되 기한 후 자료로 표시한다. */
    @Column(nullable = false)
    private OffsetDateTime reportingDeadline;

    protected DisasterEvent() {
    }

    public DisasterEvent(String disasterType, String name, OffsetDateTime occurredAt, OffsetDateTime reportingDeadline) {
        this.disasterType = disasterType;
        this.name = name;
        this.occurredAt = occurredAt;
        this.reportingDeadline = reportingDeadline;
    }

    public boolean isPastDeadline(OffsetDateTime at) {
        return at.isAfter(reportingDeadline);
    }

    public Long getId() {
        return id;
    }

    public String getDisasterType() {
        return disasterType;
    }

    public String getName() {
        return name;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public OffsetDateTime getReportingDeadline() {
        return reportingDeadline;
    }
}
