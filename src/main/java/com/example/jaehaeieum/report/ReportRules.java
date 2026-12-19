package com.example.jaehaeieum.report;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.observation.Observation;

/**
 * 신고 필수 입력과 면적 규칙. 필수 입력 누락은 AI가 아니라 이 코드로 검사한다.
 */
public final class ReportRules {

    private ReportRules() {
    }

    public static List<String> missingFields(Report report, Observation initial) {
        List<String> missing = new ArrayList<>();
        if (isBlank(report.getLocation())) missing.add("location");
        if (isBlank(report.getRegion())) missing.add("region");
        if (isBlank(report.getCropType())) missing.add("cropType");
        if (report.getCultivationAreaM2() == null) missing.add("cultivationAreaM2");
        if (report.getInitialDamageAreaM2() == null) missing.add("initialDamageAreaM2");
        if (initial == null || initial.getObservedAt() == null) missing.add("observedAt");
        return missing;
    }

    /** 면적은 음수일 수 없고, 피해 면적은 경작 면적을 넘을 수 없다. 값이 없으면 검사하지 않는다. */
    public static void validateAreas(BigDecimal cultivationAreaM2, BigDecimal damageAreaM2) {
        if (cultivationAreaM2 != null && cultivationAreaM2.signum() < 0) {
            throw ApiException.badRequest("INVALID_AREA", "경작 면적은 음수일 수 없습니다.");
        }
        if (damageAreaM2 != null && damageAreaM2.signum() < 0) {
            throw ApiException.badRequest("INVALID_AREA", "피해 면적은 음수일 수 없습니다.");
        }
        if (cultivationAreaM2 != null && damageAreaM2 != null && damageAreaM2.compareTo(cultivationAreaM2) > 0) {
            throw ApiException.badRequest("INVALID_AREA", "피해 면적이 경작 면적을 넘습니다.");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
