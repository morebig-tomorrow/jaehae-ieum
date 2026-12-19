package com.example.jaehaeieum.inspection;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import com.example.jaehaeieum.report.DamageItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InspectionTimeTest {

    final InspectionTime time = new InspectionTime(List.of(new InspectionTime.AreaTier(new BigDecimal("3000"), 0),
            new InspectionTime.AreaTier(new BigDecimal("10000"), 15)), 30);

    @ParameterizedTest
    @CsvSource({"2999.99, 0", "3000, 15", "9999, 15", "10000, 30"})
    void 총면적_구간에_따라_시간을_더한다(String area, int minutes) {
        assertThat(time.extraMinutes(items(area))).isEqualTo(minutes);
    }

    @Test
    void 항목_면적을_합치고_모르는_면적은_더하지_않는다() {
        assertThat(time.extraMinutes(items("2000", "1500", null))).isEqualTo(15);
        assertThat(time.extraMinutes(items((String) null))).isZero();
        assertThat(time.extraMinutes(List.of())).isZero();
    }

    private static List<DamageItem> items(String... areas) {
        return Stream.of(areas).map(area -> new DamageItem(1, "노지감귤",
                area == null ? null : new BigDecimal(area), null)).toList();
    }
}
