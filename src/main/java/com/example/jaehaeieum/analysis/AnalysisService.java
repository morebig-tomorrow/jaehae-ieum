package com.example.jaehaeieum.analysis;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiCallResult;
import com.example.jaehaeieum.ai.AiClient;
import com.example.jaehaeieum.analysis.dto.AnalysisResponse;
import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.evidence.Evidence;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.Observation;
import com.example.jaehaeieum.observation.ObservationRepository;
import com.example.jaehaeieum.report.Report;
import com.example.jaehaeieum.report.ReportRepository;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI 검토와 시점 비교를 실행하고 이력을 남긴다.
 * 분석 기록 저장과 AI 호출을 나눠서, AI가 실패하거나 느려도 신고·관찰 저장은 영향을 받지 않는다.
 */
@Service
public class AnalysisService {

    private final AiAnalysisRepository repository;
    private final AiClient aiClient;
    private final ObjectMapper mapper;
    private final DemoClock clock;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final ObservationRepository observations;
    private final ReportRepository reports;
    private final EvidenceService evidenceService;
    private final DisasterEventService disasterEventService;

    public AnalysisService(AiAnalysisRepository repository, AiClient aiClient, ObjectMapper mapper, DemoClock clock,
            TransactionTemplate tx, ApplicationEventPublisher events, ObservationRepository observations,
            ReportRepository reports, EvidenceService evidenceService, DisasterEventService disasterEventService) {
        this.repository = repository;
        this.aiClient = aiClient;
        this.mapper = mapper;
        this.clock = clock;
        this.tx = tx;
        this.events = events;
        this.observations = observations;
        this.reports = reports;
        this.evidenceService = evidenceService;
        this.disasterEventService = disasterEventService;
    }

    /** 신고서와 최초 사진을 /ai/review로 검토한다. 입력이 같으면 이전 결과를 그대로 돌려준다. */
    public AiAnalysis review(Report report, Observation initial, List<Evidence> evidences, DisasterEvent disaster) {
        List<Long> evidenceIds = evidences.stream().map(Evidence::getId).toList();
        String dedupKey = "REVIEW:r%d:v%d:o%s:e%s".formatted(report.getId(), report.getVersion(),
                initial == null ? "-" : initial.getId() + "@" + initial.getObservedAt() + "#"
                        + java.util.Objects.hashCode(initial.getDescription()), join(evidenceIds));
        return run(AiAgent.REVIEW, report.getId(), initial == null ? null : initial.getId(), evidenceIds, null, dedupKey,
                () -> {
                    ObjectNode request = baseRequest(report, disaster, initial);
                    request.set("evidences", evidenceArray(evidences));
                    return request;
                }, saved -> {
                });
    }

    /**
     * 추가 관찰을 바로 이전 관찰과 /ai/temporal로 비교한다. 비교 대상 관찰과 사용한 사진을 함께 저장한다.
     * 보완이 권장되면 SupplementRecommendedEvent를 발행한다.
     */
    public AiAnalysis analyzeObservation(Long observationId) {
        Observation current = observations.findById(observationId)
                .orElseThrow(() -> ApiException.notFound("관찰", observationId));
        if (current.isInitial()) {
            throw ApiException.conflict("NOTHING_TO_COMPARE", "최초 관찰은 비교할 이전 관찰이 없습니다. 신고 검토 API를 쓰세요.");
        }
        List<Observation> timeline = observations.findByReportIdOrderByObservedAtAscIdAsc(current.getReportId());
        int index = indexOf(timeline, current.getId());
        if (index <= 0) {
            throw ApiException.conflict("NOTHING_TO_COMPARE", "이 관찰보다 앞선 관찰이 없습니다.");
        }
        Observation previous = timeline.get(index - 1);
        Report report = reports.findById(current.getReportId())
                .orElseThrow(() -> ApiException.notFound("신고", current.getReportId()));
        DisasterEvent disaster = disasterEventService.get(report.getDisasterEventId());
        List<Evidence> previousEvidences = evidenceService.findByObservation(previous.getId());
        List<Evidence> currentEvidences = evidenceService.findByObservation(current.getId());
        List<Long> evidenceIds = new java.util.ArrayList<>(previousEvidences.stream().map(Evidence::getId).toList());
        evidenceIds.addAll(currentEvidences.stream().map(Evidence::getId).toList());
        String dedupKey = "TEMPORAL:o%d:c%d:e%s".formatted(current.getId(), previous.getId(), join(evidenceIds));

        return run(AiAgent.TEMPORAL, report.getId(), current.getId(), evidenceIds, previous.getId(), dedupKey, () -> {
            ObjectNode request = baseRequest(report, disaster, null);
            request.set("previous_observation", observationNode(previous, report, previousEvidences));
            request.set("current_observation", observationNode(current, report, currentEvidences));
            return request;
        }, saved -> {
            if (saved.getStatus() == AnalysisStatus.COMPLETED
                    && mapper.readTree(saved.getResultJson()).path("supplement_recommended").asBoolean(false)) {
                events.publishEvent(new SupplementRecommendedEvent(saved.getReportId(), saved.getObservationId(),
                        saved.getId()));
            }
        });
    }

    public List<AiAnalysis> findByReport(Long reportId) {
        return repository.findByReportIdOrderByCreatedAtAscIdAsc(reportId);
    }

    public AiAnalysis findLatestReview(Long reportId) {
        return repository.findFirstByReportIdAndAgentTypeOrderByIdDesc(reportId, AiAgent.REVIEW).orElse(null);
    }

    public AnalysisResponse toResponse(AiAnalysis analysis) {
        return analysis == null ? null : AnalysisResponse.from(analysis, mapper);
    }

    private AiAnalysis run(AiAgent agent, Long reportId, Long observationId, List<Long> evidenceIds,
            Long comparedObservationId, String dedupKey, java.util.function.Supplier<ObjectNode> request,
            Consumer<AiAnalysis> afterFinish) {
        var existing = repository.findByDedupKey(dedupKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        AiAnalysis analysis;
        try {
            analysis = tx.execute(status -> repository.saveAndFlush(new AiAnalysis(reportId, observationId, agent,
                    aiClient.currentSource(), evidenceIds, comparedObservationId, dedupKey, clock.now())));
        } catch (DataIntegrityViolationException e) {
            // 같은 입력의 요청이 동시에 들어와 먼저 저장된 쪽이 있다.
            return repository.findByDedupKey(dedupKey).orElseThrow(() -> e);
        }
        OffsetDateTime finishedAt;
        try {
            AiCallResult result = aiClient.call(agent, request.get());
            finishedAt = clock.now();
            analysis.complete(mapper.writeValueAsString(result.result()), finishedAt);
        } catch (RuntimeException e) {
            analysis.fail(e.getMessage(), clock.now());
        }
        AiAnalysis toSave = analysis;
        return tx.execute(status -> {
            AiAnalysis saved = repository.save(toSave);
            afterFinish.accept(saved);
            return saved;
        });
    }

    /** AI 입력에는 신고인 식별자 같은 개인정보를 넣지 않는다. */
    private ObjectNode baseRequest(Report report, DisasterEvent disaster, Observation initial) {
        ObjectNode request = mapper.createObjectNode();
        request.put("report_id", report.getReportNumber() != null ? report.getReportNumber() : "DRAFT-" + report.getId());
        ObjectNode body = request.putObject("report");
        body.put("disaster_type", disaster.getDisasterType());
        body.put("disaster_occurred_at", text(disaster.getOccurredAt()));
        body.put("location", report.getLocation());
        body.put("region", report.getRegion());
        body.put("crop_type", report.getCropType());
        body.put("cultivation_area_m2", report.getCultivationAreaM2());
        body.put("initial_damage_area_m2", report.getInitialDamageAreaM2());
        if (initial != null) {
            body.put("observed_at", text(initial.getObservedAt()));
            body.put("description", initial.getDescription());
        }
        return request;
    }

    private ObjectNode observationNode(Observation o, Report report, List<Evidence> evidences) {
        ObjectNode node = mapper.createObjectNode();
        node.put("observation_id", o.getId());
        node.put("observation_type", o.getObservationType().name());
        node.put("observed_at", text(o.getObservedAt()));
        node.put("description", o.getDescription());
        node.put("estimated_damage_area_m2", o.isInitial() ? report.getInitialDamageAreaM2() : o.getEstimatedDamageAreaM2());
        node.set("evidences", evidenceArray(evidences));
        return node;
    }

    private ArrayNode evidenceArray(List<Evidence> evidences) {
        ArrayNode array = mapper.createArrayNode();
        for (Evidence e : evidences) {
            array.addObject()
                    .put("evidence_id", e.getId())
                    .put("storage_key", e.getStorageKey())
                    .put("url", "/api/evidences/" + e.getId() + "/content")
                    .put("captured_at", text(e.getCapturedAt()));
        }
        return array;
    }

    private static String text(OffsetDateTime value) {
        return value == null ? null : DemoClock.toKst(value).toString();
    }

    private static String join(List<Long> ids) {
        return ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static int indexOf(List<Observation> list, Long id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId().equals(id)) return i;
        }
        return -1;
    }
}
