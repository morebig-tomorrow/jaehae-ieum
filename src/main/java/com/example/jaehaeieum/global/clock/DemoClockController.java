package com.example.jaehaeieum.global.clock;

import java.time.OffsetDateTime;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 시연용 날짜 진행 API. 실제 알림과 스케줄러 대신 이 API로 3일 차, 5일 차를 보여준다.
 */
@RestController
@RequestMapping("/api/demo/clock")
public class DemoClockController {

    private final DemoClock clock;

    public DemoClockController(DemoClock clock) {
        this.clock = clock;
    }

    @GetMapping
    public ClockResponse get() {
        return ClockResponse.of(clock.now());
    }

    @PostMapping("/advance")
    public ClockResponse advance(@Valid @RequestBody AdvanceRequest request) {
        return ClockResponse.of(clock.advanceDays(request.days()));
    }

    @PutMapping
    public ClockResponse set(@Valid @RequestBody SetRequest request) {
        return ClockResponse.of(clock.setNow(request.now()));
    }

    @PostMapping("/reset")
    public ClockResponse reset() {
        return ClockResponse.of(clock.reset());
    }

    public record AdvanceRequest(@Min(1) @Max(30) int days) {
    }

    public record SetRequest(@NotNull OffsetDateTime now) {
    }

    public record ClockResponse(OffsetDateTime now, java.time.LocalDate today) {
        static ClockResponse of(OffsetDateTime now) {
            return new ClockResponse(now, now.toLocalDate());
        }
    }
}
