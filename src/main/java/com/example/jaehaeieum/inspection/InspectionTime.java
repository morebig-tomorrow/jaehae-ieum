package com.example.jaehaeieum.inspection;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import com.example.jaehaeieum.report.DamageItem;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 예상 조사 시간 = 복잡도별 기본 시간 + 총면적에 따른 추가 시간. 복잡도만 AI가 판단하고 시간은 여기서 계산한다.
 *
 * @param areaTiers          면적 구간. 작은 면적부터 적는다
 * @param maxAreaExtraMinutes 마지막 구간 이상일 때의 추가 시간
 */
@ConfigurationProperties("jaehae.inspection")
record InspectionTime(List<AreaTier> areaTiers, int maxAreaExtraMinutes) {

    /** 복잡도를 모를 때(조사 계획이 없을 때)의 기본 시간. MEDIUM과 같다. */
    static final int DEFAULT_BASE_MINUTES = 60;

    record AreaTier(BigDecimal belowM2, int extraMinutes) {
    }

    /** 면적을 모르는 항목은 더하지 않는다. 모든 항목의 면적을 모르면 추가 시간이 없다. */
    int extraMinutes(List<DamageItem> items) {
        var areas = items.stream().map(DamageItem::totalAreaM2).filter(Objects::nonNull).toList();
        if (areas.isEmpty()) {
            return 0;
        }
        BigDecimal total = areas.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return areaTiers.stream().filter(tier -> total.compareTo(tier.belowM2()) < 0).findFirst()
                .map(AreaTier::extraMinutes).orElse(maxAreaExtraMinutes);
    }
}
