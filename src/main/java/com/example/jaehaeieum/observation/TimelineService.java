package com.example.jaehaeieum.observation;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.jaehaeieum.analysis.AiAnalysis;
import com.example.jaehaeieum.analysis.AnalysisService;
import com.example.jaehaeieum.evidence.Evidence;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.dto.CheckpointResponse;
import com.example.jaehaeieum.observation.dto.ObservationResponse;
import com.example.jaehaeieum.observation.dto.TimelineResponse;
import com.example.jaehaeieum.report.Report;
import com.example.jaehaeieum.report.ReportRepository;
import com.example.jaehaeieum.report.dto.ReportResponse;

@Service
@Transactional(readOnly = true)
public class TimelineService {

    private final ReportRepository reports;
    private final ObservationService observationService;
    private final EvidenceService evidenceService;
    private final AnalysisService analysisService;
    private final DemoClock clock;

    public TimelineService(ReportRepository reports, ObservationService observationService,
            EvidenceService evidenceService, AnalysisService analysisService, DemoClock clock) {
        this.reports = reports;
        this.observationService = observationService;
        this.evidenceService = evidenceService;
        this.analysisService = analysisService;
        this.clock = clock;
    }

    public TimelineResponse timeline(Long reportId) {
        Report report = reports.findById(reportId).orElseThrow(() -> ApiException.notFound("신고", reportId));
        List<Observation> observations = observationService.findByReport(reportId);
        Map<Long, List<Evidence>> evidences = evidenceService
                .findByObservations(observations.stream().map(Observation::getId).toList());
        Map<Long, List<AiAnalysis>> analyses = analysisService.findByReport(reportId).stream()
                .filter(a -> a.getObservationId() != null)
                .collect(Collectors.groupingBy(AiAnalysis::getObservationId));

        List<TimelineResponse.Entry> entries = observations.stream()
                .map(o -> new TimelineResponse.Entry(
                        ObservationResponse.from(o, o.isInitial() ? report.getInitialDamageAreaM2() : o.getEstimatedDamageAreaM2(),
                                evidences.getOrDefault(o.getId(), List.of())),
                        analyses.getOrDefault(o.getId(), List.of()).stream().map(analysisService::toResponse).toList()))
                .toList();
        var today = clock.today();
        List<CheckpointResponse> checkpoints = observationService.findCheckpoints(reportId).stream()
                .map(c -> CheckpointResponse.from(c, today))
                .toList();
        return new TimelineResponse(ReportResponse.from(report), today, entries, checkpoints);
    }
}
