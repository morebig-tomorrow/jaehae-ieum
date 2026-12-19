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

    // 접수 순서: 표선면, 성산읍, 남원읍. 배치 규칙은 오래 기다린 신고부터 팀을 고르므로
    // 이 순서면 팀 6개(팀당 360분, 기본 60분)에 시연 농민 신고까지 36건이 모두 들어간다.
    private static final String[][] VILLAGES = {
            {"표선면", "세화리", "하천리", "토산리", "가시리"},
            {"성산읍", "신산리", "신풍리", "난산리", "수산리", "고성리", "온평리"},
            {"남원읍", "위미리", "신례리", "하례리", "남원리", "태흥리", "한남리", "수망리"},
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
                String crop = CROPS[r][i % CROPS[r].length];
                int cultivation = 1500 + (n * 373) % 3500;
                int damage = Math.round(cultivation * (20 + (n * 7) % 41) / 1000f) * 10;
                seeds.add(new VirtualReport(
                        "seed-virtual-report-%02d".formatted(n),
                        disasterId,
                        FARMER_PREFIX + "%02d".formatted(n),
                        "서귀포시 %s %s (가상 농지 %02d)".formatted(region, village, n),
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
