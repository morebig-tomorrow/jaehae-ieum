package com.example.jaehaeieum.report.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.jaehaeieum.report.DamageItem;

import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.MonitoringStatus;
import com.example.jaehaeieum.report.Report;
import com.example.jaehaeieum.report.ReportStatus;

public record ReportResponse(Long id, String reportNumber, Long disasterEventId, String farmerId, String location,
        String region, String cropType, BigDecimal cultivationAreaM2, BigDecimal initialDamageAreaM2,
        OffsetDateTime reportedAt, ReportStatus status, MonitoringStatus monitoringStatus,
        String supplementUnavailableReason, OffsetDateTime createdAt, List<DamageItem> damageItems) {

    public static ReportResponse from(Report r) {
        return new ReportResponse(r.getId(), r.getReportNumber(), r.getDisasterEventId(), r.getFarmerId(),
                r.getLocation(), r.getRegion(), r.getCropType(), r.getCultivationAreaM2(), r.getInitialDamageAreaM2(),
                DemoClock.toKst(r.getReportedAt()), r.getStatus(), r.getMonitoringStatus(),
                r.getSupplementUnavailableReason(), DemoClock.toKst(r.getCreatedAt()), r.getDamageItems());
    }
}
