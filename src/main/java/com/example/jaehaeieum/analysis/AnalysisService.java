package com.example.jaehaeieum.analysis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiClient;
import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.dto.AnalysisResponse;
import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.evidence.Evidence;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.Observation;
import com.example.jaehaeieum.report.DamageItem;
import com.example.jaehaeieum.report.DamageQuantity;
import com.example.jaehaeieum.report.Report;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI 신고 검토를 실행하고 이력을 남긴다.
 * 분석 기록 저장과 AI 호출을 나눠서, AI가 실패하거나 느려도 신고·관찰 저장은 영향을 받지 않는다.
 * 요청 형식은 jaehae-ieum-ai 저장소의 docs/api-contract.md을 따른다.
 */
@Service
public class AnalysisService {

    private final AiAnalysisRepository repository;
    private final AiClient aiClient;
    private final ObjectMapper mapper;
    private final DemoClock clock;
    private final TransactionTemplate tx;
    private final EvidenceService evidenceService;

    public AnalysisService(AiAnalysisRepository repository, AiClient aiClient, ObjectMapper mapper, DemoClock clock,
            TransactionTemplate tx, EvidenceService evidenceService) {
        this.repository = repository;
        this.aiClient = aiClient;
        this.mapper = mapper;
        this.clock = clock;
        this.tx = tx;
        this.evidenceService = evidenceService;
    }

    /** 신고서와 최초 관찰(사진 포함)을 /ai/review로 검토한다. 입력이 같으면 이전 결과를 그대로 돌려준다. */
    public AiAnalysis review(Report report, Observation initial, List<Evidence> evidences, DisasterEvent disaster) {
        List<Long> evidenceIds = ids(evidences);
        String dedupKey = "REVIEW:v09:r" + report.getId() + ":" + digest("v" + report.getVersion() + "|o" + initial.getId()
                + "@" + initial.getObservedAt() + "#" + Objects.hashCode(initial.getDescription()) + "#"
                + initial.getSymptoms() + "|e" + evidenceKey(evidences));
        return runReview(report.getId(), initial.getId(), evidenceIds, dedupKey, () -> {
            ObjectNode request = mapper.createObjectNode();
            request.set("report", reportInput(report, disaster));
            request.set("observation", observationInput(initial, evidences, previousPhotos(report.getId())));
            // 웹 촬영 가이드의 재해 유형별 photoDefaults와 동일한 순서로 보낸다.
            ArrayNode subjects = request.putArray("required_subjects");
            switch (disaster.getDisasterType()) {
                case "STRONG_WIND" -> subjects.add("DAMAGE_ZONE").add("WHOLE_TREE").add("FIELD_OVERVIEW");
                case "FLOODING", "HEAVY_RAIN" -> subjects.add("DAMAGE_ZONE").add("FIELD_OVERVIEW").add("CLOSE_UP");
                default -> subjects.add("CLOSE_UP").add("WHOLE_TREE").add("FIELD_OVERVIEW");
            }
            return request;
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

    private AiAnalysis runReview(Long reportId, Long observationId, List<Long> evidenceIds,
            String inputKey, Supplier<ObjectNode> request) {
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
            analysis = tx.execute(status -> repository.saveAndFlush(new AiAnalysis(reportId, observationId, AiAgent.REVIEW,
                    AiSource.LIVE, evidenceIds, List.of(), dedupKey, clock.now())));
        } catch (DataIntegrityViolationException e) {
            // 같은 입력의 요청이 동시에 들어와 먼저 저장된 쪽이 있다.
            return repository.findByDedupKey(dedupKey).orElseThrow(() -> e);
        }
        try {
            var result = aiClient.call(AiAgent.REVIEW, request.get());
            analysis.complete(mapper.writeValueAsString(result.result()), result.nextAction(), result.source(),
                    clock.now());
        } catch (RuntimeException e) {
            analysis.fail(e.getMessage(), clock.now());
        }
        AiAnalysis toSave = analysis;
        return tx.execute(status -> repository.save(toSave));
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

    /** 가장 최근에 끝난 검토의 사진별 분석. 사진을 대체해도 이력은 그대로 두고, 요청에는 지금 사진과 짝이 맞는 것만 쓴다. */
    private Map<String, JsonNode> previousPhotos(Long reportId) {
        Map<String, JsonNode> photos = new HashMap<>();
        repository.findFirstByReportIdAndAgentTypeAndSourceAndStatusOrderByIdDesc(
                reportId, AiAgent.REVIEW, AiSource.LIVE, AnalysisStatus.COMPLETED).ifPresent(review -> {
                    for (JsonNode photo : mapper.readTree(review.getResultJson()).path("photos")) {
                        photos.put(photo.path("evidence_id").asString(), photo);
                    }
                });
        return photos;
    }

    private ObjectNode observationInput(Observation o, List<Evidence> evidences, Map<String, JsonNode> previousPhotos) {
        ObjectNode node = mapper.createObjectNode();
        node.put("observation_id", String.valueOf(o.getId()));
        node.put("observation_type", o.getObservationType().name());
        node.put("observed_at", text(o.getObservedAt()));
        node.put("submitted_at", text(o.getSubmittedAt()));
        node.put("description", o.getDescription());
        ArrayNode symptoms = node.putArray("symptoms");
        o.getSymptoms().forEach(symptoms::add);
        ArrayNode array = node.putArray("evidences");
        for (Evidence e : evidences) {
            ObjectNode photo = array.addObject()
                    .put("evidence_id", String.valueOf(e.getId()))
                    .put("captured_at", text(e.getCapturedAt()))
                    .put("subject", e.getSubject().name())
                    .put("source", e.getSource().name())
                    .put("damage_item_no", e.getDamageItemNo());
            JsonNode previous = previousPhotos.get(e.getId().toString());
            if (previous != null && e.getSubject().name().equals(previous.path("subject").asString())) {
                photo.set("photo_analysis", previous);
            } else {
                photo.put("image_url", evidenceService.toDataUrl(e));
            }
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

    private static String digest(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
