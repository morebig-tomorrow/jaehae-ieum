package com.example.jaehaeieum.analysis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiCallResult;
import com.example.jaehaeieum.ai.AiCallException;
import com.example.jaehaeieum.ai.AiClient;
import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.dto.AnalysisResponse;
import com.example.jaehaeieum.analysis.dto.PhotoCheckResponse;
import com.example.jaehaeieum.analysis.dto.PhotoCheckResponse.Status;
import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.evidence.Evidence;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.evidence.PhotoSubject;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.Observation;
import com.example.jaehaeieum.observation.ItemEstimate;
import com.example.jaehaeieum.observation.ObservationRepository;
import com.example.jaehaeieum.report.DamageItem;
import com.example.jaehaeieum.report.DamageQuantity;
import com.example.jaehaeieum.report.Report;
import com.example.jaehaeieum.report.ReportRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI 검토와 시점 비교를 실행하고 이력을 남긴다.
 * 분석 기록 저장과 AI 호출을 나눠서, AI가 실패하거나 느려도 신고·관찰 저장은 영향을 받지 않는다.
 * 요청 형식은 jaehae-ieum-ai 저장소의 docs/api-contract.md (v0.5)를 따른다.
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

    /** 사진 한 장의 촬영 적합성을 확인한다. 신고, 증거 파일, 분석 이력은 생성하지 않는다. */
    public PhotoCheckResponse checkPhoto(Long disasterEventId, PhotoSubject subject, MultipartFile photo) {
        switch (subject) {
            case CLOSE_UP, WHOLE_TREE, FIELD_OVERVIEW, DAMAGE_ZONE -> { }
            default -> throw ApiException.badRequest("INVALID_PHOTO_SUBJECT", "확인할 촬영 대상을 선택해 주세요.");
        }
        String imageUrl = evidenceService.toDataUrl(photo);
        DisasterEvent disaster = disasterEventService.get(disasterEventId);
        ObjectNode request = mapper.createObjectNode()
                .put("check_id", "PHOTO-CHECK-" + UUID.randomUUID())
                .put("disaster_type", disaster.getDisasterType())
                .put("disaster_name", disaster.getName())
                .put("subject", subject.name())
                .put("image_url", imageUrl);

        try {
            JsonNode result = aiClient.call(AiAgent.PHOTO_CHECK, request).result();
            JsonNode message = result.path("message");
            if (message.isString() && !message.asString().isBlank()) {
                switch (result.path("status").asString("")) {
                    case "SUITABLE":
                        return new PhotoCheckResponse(Status.SUITABLE, message.asString());
                    case "RETAKE":
                        return new PhotoCheckResponse(Status.RETAKE, message.asString());
                    default:
                        break;
                }
            }
        } catch (AiCallException e) {
            // 사진 확인이 실패해도 사용자가 현재 사진으로 초안을 만들 수 있다.
        }
        return new PhotoCheckResponse(Status.UNAVAILABLE,
                "사진을 확인하지 못했어요. 다시 확인하거나 현재 사진으로 초안을 만들 수 있어요.");
    }

    /** 신고서와 최초 관찰(사진 포함)을 /ai/review로 검토한다. 입력이 같으면 이전 결과를 그대로 돌려준다. */
    public AiAnalysis review(Report report, Observation initial, List<Evidence> evidences, DisasterEvent disaster) {
        List<Long> evidenceIds = ids(evidences);
        String dedupKey = "REVIEW:v05:r" + report.getId() + ":" + digest("v" + report.getVersion() + "|o" + initial.getId()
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
        String dedupKey = "TEMPORAL:v05:o" + current.getId() + ":" + digest("c" + previousIds + "|e"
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
        return repository.findByReportIdAndSourceOrderByCreatedAtAscIdAsc(reportId, AiSource.LIVE);
    }

    public AiAnalysis findLatestReview(Long reportId) {
        return repository.findFirstByReportIdAndAgentTypeAndSourceOrderByIdDesc(reportId, AiAgent.REVIEW, AiSource.LIVE).orElse(null);
    }

    public AnalysisResponse toResponse(AiAnalysis analysis) {
        return analysis == null ? null : AnalysisResponse.from(analysis, mapper);
    }

    private boolean supplementRecommended(AiAnalysis analysis) {
        return CREATE_SUPPLEMENT_DRAFT.equals(analysis.getNextAction())
                || mapper.readTree(analysis.getResultJson()).path("supplement_recommended").asBoolean(false);
    }

    private AiAnalysis run(AiAgent agent, Long reportId, Long observationId, List<Long> evidenceIds,
            List<Long> comparedObservationIds, String inputKey, Supplier<ObjectNode> request,
            BiConsumer<AiAnalysis, AiCallResult> onSuccess, Consumer<AiAnalysis> afterSave) {
        String dedupKey = "LIVE:" + inputKey;
        var existing = repository.findByDedupKey(dedupKey);
        if (existing.isEmpty()) {
            existing = repository.findByDedupKey(inputKey).filter(row -> row.getSource() == AiSource.LIVE);
        }
        if (existing.isPresent()) {
            return existing.get();
        }
        AiAnalysis analysis;
        try {
            analysis = tx.execute(status -> repository.saveAndFlush(new AiAnalysis(reportId, observationId, agent,
                    AiSource.LIVE, evidenceIds, comparedObservationIds, dedupKey, clock.now())));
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
        ObjectNode node = disasterInput(disaster);
        node.put("report_id", report.getReportNumber() != null ? report.getReportNumber() : "DRAFT-" + report.getId());
        node.put("reported_at", text(report.getReportedAt()));
        node.put("region", report.getRegion());
        ArrayNode items = node.putArray("damage_items");
        for (DamageItem item : report.getDamageItems()) {
            items.addObject().put("item_no", item.itemNo()).put("facility_name", item.facilityName())
                    .put("total_area_m2", item.totalAreaM2())
                    .set("reported_quantity", quantityInput(item.reportedQuantity()));
        }
        return node;
    }

    private ObjectNode disasterInput(DisasterEvent disaster) {
        return mapper.createObjectNode()
                .put("disaster_event_id", String.valueOf(disaster.getId()))
                .put("disaster_type", disaster.getDisasterType())
                .put("disaster_name", disaster.getName())
                .put("disaster_occurred_at", DemoClock.toKst(disaster.getOccurredAt()).toLocalDate().toString());
    }

    /** ObservationInput. 최초 물량은 ReportInput에 있고 추가 추정값은 관찰별로 전달한다. */
    private ObjectNode observationInput(Observation o, Report report, List<Evidence> evidences) {
        ObjectNode node = mapper.createObjectNode();
        node.put("observation_id", String.valueOf(o.getId()));
        node.put("observation_type", o.getObservationType().name());
        node.put("observed_at", text(o.getObservedAt()));
        node.put("submitted_at", text(o.getSubmittedAt()));
        node.put("description", o.getDescription());
        ArrayNode symptoms = node.putArray("symptoms");
        o.getSymptoms().forEach(symptoms::add);
        List<ItemEstimate> estimates = o.getItemEstimates();
        if (!o.isInitial() && estimates.isEmpty() && o.getEstimatedDamageAreaM2() != null
                && report.getDamageItems().size() == 1) {
            estimates = List.of(new ItemEstimate(report.getDamageItems().getFirst().itemNo(),
                    DamageQuantity.squareMetres(o.getEstimatedDamageAreaM2())));
        }
        ArrayNode items = node.putArray("item_estimates");
        for (ItemEstimate estimate : estimates) {
            items.addObject().put("item_no", estimate.itemNo())
                    .set("reported_quantity", quantityInput(estimate.reportedQuantity()));
        }
        ArrayNode array = node.putArray("evidences");
        for (Evidence e : evidences) {
            array.addObject()
                    .put("evidence_id", String.valueOf(e.getId()))
                    .put("image_url", evidenceService.toDataUrl(e))
                    .put("captured_at", text(e.getCapturedAt()))
                    .put("subject", e.getSubject().name())
                    .put("source", e.getSource().name())
                    .put("damage_item_no", e.getDamageItemNo());
        }
        return node;
    }

    private JsonNode quantityInput(DamageQuantity value) {
        return value == null ? mapper.nullNode()
                : mapper.createObjectNode().put("value", value.value()).put("unit", value.unit());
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
