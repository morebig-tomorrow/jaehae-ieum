package com.example.jaehaeieum.analysis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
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

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI 검토와 시점 비교를 실행하고 이력을 남긴다.
 * 분석 기록 저장과 AI 호출을 나눠서, AI가 실패하거나 느려도 신고·관찰 저장은 영향을 받지 않는다.
 * 요청 형식은 jaehae-ieum-ai 저장소의 docs/api-contract.md (v0.2)를 따른다.
 */
@Service
public class AnalysisService {

    static final String CREATE_SUPPLEMENT_DRAFT = "CREATE_SUPPLEMENT_DRAFT";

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

    /** 신고서와 최초 관찰(사진 포함)을 /ai/review로 검토한다. 입력이 같으면 이전 결과를 그대로 돌려준다. */
    public AiAnalysis review(Report report, Observation initial, List<Evidence> evidences, DisasterEvent disaster) {
        List<Long> evidenceIds = ids(evidences);
        String dedupKey = "REVIEW:r" + report.getId() + ":" + digest("v" + report.getVersion() + "|o" + initial.getId()
                + "@" + initial.getObservedAt() + "#" + Objects.hashCode(initial.getDescription()) + "#"
                + initial.getSymptoms() + "|e" + evidenceKey(evidences));
        return run(AiAgent.REVIEW, report.getId(), initial.getId(), evidenceIds, List.of(), dedupKey, () -> {
            ObjectNode request = mapper.createObjectNode();
            request.set("report", reportInput(report, disaster));
            request.set("observation", observationInput(initial, report, evidences));
            return request;
        }, (analysis, result) -> {
        }, saved -> {
        });
    }

    /**
     * 추가 관찰을 그 이전의 모든 관찰(최초 신고 포함)과 /ai/temporal로 비교한다.
     * AI가 실제로 비교에 쓴 관찰 ID와 사용한 사진을 함께 저장하고, 보완이 권장되면 SupplementRecommendedEvent를 발행한다.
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
        List<Observation> previous = timeline.subList(0, index);
        Report report = reports.findById(current.getReportId())
                .orElseThrow(() -> ApiException.notFound("신고", current.getReportId()));
        DisasterEvent disaster = disasterEventService.get(report.getDisasterEventId());

        List<List<Evidence>> previousEvidences = previous.stream()
                .map(o -> evidenceService.findByObservation(o.getId())).toList();
        List<Evidence> currentEvidences = evidenceService.findByObservation(current.getId());
        List<Long> evidenceIds = new ArrayList<>();
        previousEvidences.forEach(list -> evidenceIds.addAll(ids(list)));
        evidenceIds.addAll(ids(currentEvidences));
        List<Long> previousIds = previous.stream().map(Observation::getId).toList();
        String dedupKey = "TEMPORAL:o" + current.getId() + ":" + digest("c" + previousIds + "|e"
                + previousEvidences.stream().map(AnalysisService::evidenceKey).collect(Collectors.joining(";"))
                + ";" + evidenceKey(currentEvidences));

        return run(AiAgent.TEMPORAL, report.getId(), current.getId(), evidenceIds, previousIds, dedupKey, () -> {
            ObjectNode request = mapper.createObjectNode();
            request.set("report", reportInput(report, disaster));
            ArrayNode previousNodes = request.putArray("previous_observations");
            for (int i = 0; i < previous.size(); i++) {
                previousNodes.add(observationInput(previous.get(i), report, previousEvidences.get(i)));
            }
            request.set("current_observation", observationInput(current, report, currentEvidences));
            return request;
        }, (analysis, result) -> {
            List<Long> compared = new ArrayList<>();
            for (JsonNode id : result.result().path("compared_observation_ids")) {
                Long value = parseId(id);
                if (value != null && previousIds.contains(value)) compared.add(value);
            }
            if (!compared.isEmpty()) analysis.useComparedObservations(compared);
        }, saved -> {
            if (saved.getStatus() == AnalysisStatus.COMPLETED && supplementRecommended(saved)) {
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

    private boolean supplementRecommended(AiAnalysis analysis) {
        return CREATE_SUPPLEMENT_DRAFT.equals(analysis.getNextAction())
                || mapper.readTree(analysis.getResultJson()).path("supplement_recommended").asBoolean(false);
    }

    private AiAnalysis run(AiAgent agent, Long reportId, Long observationId, List<Long> evidenceIds,
            List<Long> comparedObservationIds, String dedupKey, Supplier<ObjectNode> request,
            BiConsumer<AiAnalysis, AiCallResult> onSuccess, Consumer<AiAnalysis> afterSave) {
        var existing = repository.findByDedupKey(dedupKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        AiAnalysis analysis;
        try {
            analysis = tx.execute(status -> repository.saveAndFlush(new AiAnalysis(reportId, observationId, agent,
                    aiClient.expectedSource(), evidenceIds, comparedObservationIds, dedupKey, clock.now())));
        } catch (DataIntegrityViolationException e) {
            // 같은 입력의 요청이 동시에 들어와 먼저 저장된 쪽이 있다.
            return repository.findByDedupKey(dedupKey).orElseThrow(() -> e);
        }
        try {
            AiCallResult result = aiClient.call(agent, request.get());
            analysis.complete(mapper.writeValueAsString(result.result()), result.nextAction(), result.source(),
                    clock.now());
            onSuccess.accept(analysis, result);
        } catch (RuntimeException e) {
            analysis.fail(e.getMessage(), clock.now());
        }
        AiAnalysis toSave = analysis;
        return tx.execute(status -> {
            AiAnalysis saved = repository.save(toSave);
            afterSave.accept(saved);
            return saved;
        });
    }

    /** ReportInput. 신고인 식별자와 주소는 보내지 않고 위치는 권역만 보낸다. */
    private ObjectNode reportInput(Report report, DisasterEvent disaster) {
        ObjectNode node = mapper.createObjectNode();
        node.put("report_id", report.getReportNumber() != null ? report.getReportNumber() : "DRAFT-" + report.getId());
        node.put("disaster_event_id", String.valueOf(disaster.getId()));
        node.put("disaster_type", disaster.getDisasterType());
        node.put("disaster_occurred_at", DemoClock.toKst(disaster.getOccurredAt()).toLocalDate().toString());
        node.put("reported_at", text(report.getReportedAt()));
        node.put("region", report.getRegion());
        node.put("crop_type", report.getCropType());
        node.put("cultivation_area_m2", report.getCultivationAreaM2());
        node.put("initial_damage_area_m2", report.getInitialDamageAreaM2());
        return node;
    }

    /** ObservationInput. 최초 관찰의 추정 면적은 신고의 initialDamageAreaM2다. */
    private ObjectNode observationInput(Observation o, Report report, List<Evidence> evidences) {
        ObjectNode node = mapper.createObjectNode();
        node.put("observation_id", String.valueOf(o.getId()));
        node.put("observation_type", o.getObservationType().name());
        node.put("observed_at", text(o.getObservedAt()));
        node.put("submitted_at", text(o.getSubmittedAt()));
        node.put("description", o.getDescription());
        ArrayNode symptoms = node.putArray("symptoms");
        o.getSymptoms().forEach(symptoms::add);
        node.put("estimated_damage_area_m2", o.isInitial() ? report.getInitialDamageAreaM2() : o.getEstimatedDamageAreaM2());
        ArrayNode array = node.putArray("evidences");
        for (Evidence e : evidences) {
            array.addObject()
                    .put("evidence_id", String.valueOf(e.getId()))
                    .put("image_url", evidenceService.toDataUrl(e))
                    .put("captured_at", text(e.getCapturedAt()))
                    .put("subject", e.getSubject().name())
                    .put("source", e.getSource().name());
        }
        return node;
    }

    private static String text(OffsetDateTime value) {
        return value == null ? null : DemoClock.toKst(value).toString();
    }

    private static List<Long> ids(List<Evidence> evidences) {
        return evidences.stream().map(Evidence::getId).toList();
    }

    /** 사진 ID와 촬영 대상. 촬영 대상만 바뀌어도 다른 입력으로 본다. */
    private static String evidenceKey(List<Evidence> evidences) {
        return evidences.stream().map(e -> e.getId() + ":" + e.getSubject()).sorted().collect(Collectors.joining(","));
    }

    private static Long parseId(JsonNode node) {
        try {
            return node.isNumber() ? node.asLong() : Long.valueOf(node.asString().trim());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String digest(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int indexOf(List<Observation> list, Long id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId().equals(id)) return i;
        }
        return -1;
    }
}
