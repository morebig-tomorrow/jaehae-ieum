package com.example.jaehaeieum.disaster;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.jaehaeieum.global.clock.DemoClock;

/** 신고 양식에서 재해 사건을 고르기 위한 조회 API. */
@RestController
@RequestMapping("/api/disasters")
public class DisasterEventController {

    private final DisasterEventService service;

    public DisasterEventController(DisasterEventService service) {
        this.service = service;
    }

    @GetMapping
    public List<DisasterEventResponse> list() {
        return service.findAll().stream().map(DisasterEventResponse::from).toList();
    }

    public record DisasterEventResponse(Long id, String disasterType, String name, OffsetDateTime occurredAt,
            OffsetDateTime reportingDeadline) {
        static DisasterEventResponse from(DisasterEvent e) {
            return new DisasterEventResponse(e.getId(), e.getDisasterType(), e.getName(),
                    DemoClock.toKst(e.getOccurredAt()), DemoClock.toKst(e.getReportingDeadline()));
        }
    }
}
