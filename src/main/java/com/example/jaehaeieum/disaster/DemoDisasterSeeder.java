package com.example.jaehaeieum.disaster;

import java.time.OffsetDateTime;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 비어 있는 DB에 시연용 가상 재해 사건을 넣는다. 신고 기한은 보고요령 제7조의 10일 원칙을 따른 가정값이다.
 */
@Component
@Order(0)
@ConditionalOnProperty(name = "jaehae.demo.seed-data", havingValue = "true")
public class DemoDisasterSeeder implements ApplicationRunner {

    private final DisasterEventRepository repository;

    public DemoDisasterSeeder(DisasterEventRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            return;
        }
        repository.save(new DisasterEvent(
                "HAIL",
                "2026-12-06 제주 우박 (가상 시연 사례)",
                OffsetDateTime.parse("2026-12-06T15:00:00+09:00"),
                OffsetDateTime.parse("2026-12-16T23:59:59+09:00")));
    }
}
