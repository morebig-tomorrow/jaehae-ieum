package com.example.jaehaeieum.global.clock;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 시연용 시계. 재관찰 일정과 제출 시각은 실제 시계 대신 이 시계를 따른다.
 * 실제 시각에 offset을 더하는 방식이라 시간은 계속 흐르고, 날짜 진행 버튼은 offset만 늘린다.
 * 서버 메모리에만 있으므로 재시작하면 시작 시각으로 돌아간다.
 */
@Component
public class DemoClock {

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final OffsetDateTime configuredStart;
    private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);

    public DemoClock(@Value("${jaehae.demo.clock-start:}") String clockStart) {
        this.configuredStart = clockStart == null || clockStart.isBlank() ? null : OffsetDateTime.parse(clockStart);
        reset();
    }

    public OffsetDateTime now() {
        return OffsetDateTime.now(ZONE).plus(offset.get());
    }

    public LocalDate today() {
        return now().toLocalDate();
    }

    public OffsetDateTime setNow(OffsetDateTime target) {
        offset.set(Duration.between(OffsetDateTime.now(ZONE), target));
        return now();
    }

    public OffsetDateTime advanceDays(int days) {
        offset.updateAndGet(current -> current.plusDays(days));
        return now();
    }

    public OffsetDateTime reset() {
        return configuredStart == null ? setNow(OffsetDateTime.now(ZONE)) : setNow(configuredStart);
    }

    /** DB에서 읽은 시각은 UTC로 돌아오므로 응답에 쓰기 전에 한국 시간으로 맞춘다. */
    public static OffsetDateTime toKst(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(ZONE).toOffsetDateTime();
    }
}
