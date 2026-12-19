package com.example.jaehaeieum.disaster;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 시연용 가상 재해 사건을 넣는다. 신고 기한은 보고요령 제7조의 10일 원칙을 따른 가정값이다.
 * 이름이 같은 사건이 이미 있으면 건너뛰므로, 기존 DB에도 새로 추가한 사건만 들어간다.
 * 우박은 시연 시나리오의 기준 사건이라 항상 첫 번째로 넣는다.
 */
@Component
@Order(0)
@ConditionalOnProperty(name = "jaehae.demo.seed-data", havingValue = "true")
public class DemoDisasterSeeder implements ApplicationRunner {

    private static final List<Seed> SEEDS = List.of(
            new Seed("HAIL", "2026-12-06 제주 우박 (가상 시연 사례)",
                    "2026-12-06T15:00:00+09:00", "2026-12-16T23:59:59+09:00"),
            new Seed("STRONG_WIND", "2026-12-04 제주 강풍 (가상 시연 사례)",
                    "2026-12-04T09:00:00+09:00", "2026-12-14T23:59:59+09:00"),
            new Seed("COLD_DAMAGE", "2026-12-05 제주 한파 냉해 (가상 시연 사례)",
                    "2026-12-05T05:00:00+09:00", "2026-12-15T23:59:59+09:00"),
            // 신고 기간이 끝난 사건. 신고 화면의 재해 선택에 나오지 않는 경우를 보여준다.
            new Seed("HEAVY_RAIN", "2026-11-18 제주 집중호우 (가상 시연 사례)",
                    "2026-11-18T14:00:00+09:00", "2026-11-28T23:59:59+09:00"));

    private final DisasterEventRepository repository;

    public DemoDisasterSeeder(DisasterEventRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Set<String> existing = repository.findAll().stream()
                .map(DisasterEvent::getName)
                .collect(Collectors.toSet());
        for (Seed seed : SEEDS) {
            if (!existing.contains(seed.name())) {
                repository.save(new DisasterEvent(seed.type(), seed.name(),
                        OffsetDateTime.parse(seed.occurredAt()), OffsetDateTime.parse(seed.deadline())));
            }
        }
    }

    private record Seed(String type, String name, String occurredAt, String deadline) {
    }
}
