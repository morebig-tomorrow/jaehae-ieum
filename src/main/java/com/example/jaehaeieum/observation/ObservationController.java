package com.example.jaehaeieum.observation;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.observation.dto.CreateObservationRequest;
import com.example.jaehaeieum.observation.dto.ObservationResponse;
import com.example.jaehaeieum.observation.dto.TimelineResponse;
import com.example.jaehaeieum.report.ReportRepository;

@RestController
@RequestMapping("/api")
public class ObservationController {

    private final ObservationService service;
    private final TimelineService timelineService;
    private final EvidenceService evidenceService;
    private final ReportRepository reports;

    public ObservationController(ObservationService service, TimelineService timelineService,
            EvidenceService evidenceService, ReportRepository reports) {
        this.service = service;
        this.timelineService = timelineService;
        this.evidenceService = evidenceService;
        this.reports = reports;
    }

    /** 추가 피해 기록. 분석은 이어서 POST /api/observations/{id}/analyze를 부른다. */
    @PostMapping("/reports/{reportId}/observations")
    public ResponseEntity<ObservationResponse> add(@PathVariable Long reportId,
            @Valid @RequestBody CreateObservationRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Observation saved = service.addFollowUp(reportId, request.observedAt(), request.description(),
                request.symptoms(), request.estimatedDamageAreaM2(), request.evidenceIds() == null ? List.of() : request.evidenceIds(),
                idempotencyKey, request.itemEstimates());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @GetMapping("/observations/{id}")
    public ObservationResponse get(@PathVariable Long id) {
        return toResponse(service.get(id));
    }

    @GetMapping("/reports/{reportId}/timeline")
    public TimelineResponse timeline(@PathVariable Long reportId) {
        return timelineService.timeline(reportId);
    }

    private ObservationResponse toResponse(Observation o) {
        var area = o.isInitial()
                ? reports.findById(o.getReportId()).map(r -> r.getInitialDamageAreaM2()).orElse(null)
                : o.getEstimatedDamageAreaM2();
        return ObservationResponse.from(o, area, evidenceService.findByObservation(o.getId()));
    }
}
