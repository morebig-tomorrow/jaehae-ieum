package com.example.jaehaeieum.report;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.jaehaeieum.disaster.DisasterEventService;

/**
 * 시연 8단계용 가상 신고 35건. 시연 농민의 신고 1건과 합쳐 36건이 되고,
 * 권역별로 남원읍 18건, 성산읍 12건, 표선면 6건이 된다.
 * 모두 가상 사례이며 면적과 접수 시각은 시뮬레이션 값이다.
 */
@Component
@Order(10)
@ConditionalOnProperty(name = "jaehae.demo.seed-reports", havingValue = "true")
class DemoReportSeeder implements ApplicationRunner {

    static final String FARMER_PREFIX = "virtual-farmer-";

    // 권역별 건수와 면적은 시연 농민 신고까지 36건이 가상 팀 6개(팀당 480분)에 모두 들어가게 맞췄다.
    private static final String[][] VILLAGES = {
            {"표선면", "세화리", "하천리", "토산리", "가시리"},
            {"성산읍", "신산리", "신풍리", "난산리", "수산리", "고성리", "온평리"},
            {"남원읍", "위미리", "신례리", "하례리", "남원리", "태흥리", "한남리", "수망리"},
    };
    /** 리의 대략적 위치(위도, 경도). VILLAGES와 같은 순서다. 실제 농가나 지번의 좌표가 아니다. */
    private static final double[][][] VILLAGE_LOCATIONS = {
            {{33.318, 126.808}, {33.339, 126.848}, {33.312, 126.782}, {33.353, 126.768}},
            {{33.375, 126.880}, {33.356, 126.855}, {33.394, 126.873}, {33.426, 126.876}, {33.449, 126.913},
                    {33.404, 126.897}},
            {{33.274, 126.659}, {33.284, 126.625}, {33.272, 126.613}, {33.280, 126.715}, {33.288, 126.745},
                    {33.313, 126.704}, {33.322, 126.718}},
    };
    private static final int[] COUNTS = {6, 12, 17};
    private static final String[][] CROPS = {
            {"노지감귤", "브로콜리"},
            {"월동무", "월동무", "당근", "노지감귤"},
            {"노지감귤", "노지감귤", "노지감귤", "만감류"},
    };
    private static final List<List<String>> SYMPTOMS = List.of(
            List.of("과피 상처"), List.of("과피 상처", "낙과"), List.of("잎 찢김"),
            List.of("과피 상처", "변색"), List.of("낙과"), List.of("잎 손상", "표면 상처"));

    private final ReportService reports;
    private final DisasterEventService disasters;

    DemoReportSeeder(ReportService reports, DisasterEventService disasters) {
        this.reports = reports;
        this.disasters = disasters;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var events = disasters.findAll();
        if (events.isEmpty()) {
            return;
        }
        Long disasterId = events.getFirst().getId();
        plan(disasterId).forEach(reports::seedVirtual);
    }

    static List<VirtualReport> plan(Long disasterId) {
        List<VirtualReport> seeds = new ArrayList<>();
        OffsetDateTime first = OffsetDateTime.parse("2026-12-06T18:00:00+09:00");
        int n = 0;
        for (int r = 0; r < VILLAGES.length; r++) {
            for (int i = 0; i < COUNTS[r]; i++) {
                n++;
                String region = VILLAGES[r][0];
                String village = VILLAGES[r][1 + i % (VILLAGES[r].length - 1)];
                double[] center = VILLAGE_LOCATIONS[r][i % VILLAGE_LOCATIONS[r].length];
                String crop = CROPS[r][i % CROPS[r].length];
                int cultivation = 1500 + (n * 373) % 3500;
                int damage = Math.round(cultivation * (20 + (n * 7) % 41) / 1000f) * 10;
                seeds.add(new VirtualReport(
                        "seed-virtual-report-%02d".formatted(n),
                        disasterId,
                        FARMER_PREFIX + "%02d".formatted(n),
                        "서귀포시 %s %s (가상 농지 %02d)".formatted(region, village, n),
                        // 같은 리의 가상 농지가 겹치지 않게 중심에서 최대 약 500m 흩어 놓는다.
                        center[0] + ((n * 37) % 11 - 5) * 0.0008,
                        center[1] + ((n * 53) % 11 - 5) * 0.0008,
                        region,
                        crop,
                        BigDecimal.valueOf(cultivation),
                        BigDecimal.valueOf(damage),
                        first.plusMinutes(n * 23L),
                        "우박 피해 가상 신고 (시연용)",
                        SYMPTOMS.get(n % SYMPTOMS.size())));
            }
        }
        return seeds;
    }
}
