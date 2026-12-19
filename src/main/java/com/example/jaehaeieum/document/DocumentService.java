package com.example.jaehaeieum.document;

import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.example.jaehaeieum.ai.*;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.inspection.FruitCountService;
import com.example.jaehaeieum.inspection.InspectionCaseInput;
import com.example.jaehaeieum.inspection.InspectionService;
import com.example.jaehaeieum.observation.TimelineService;
import com.example.jaehaeieum.report.DamageQuantity;
import com.example.jaehaeieum.report.dto.ReportResponse;
import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Service
public class DocumentService {
    private final DocumentRepository documents;
    private final InspectionService inspections;
    private final FruitCountService fruitCounts;
    private final ReportService reports;
    private final TimelineService timelines;
    private final DisasterEventService disasters;
    private final DemoClock clock;
    private final InspectionCaseInput inputs;
    private final AiClient ai;
    private final ObjectMapper mapper;
    private final TransactionTemplate writes;

    public DocumentService(DocumentRepository documents, InspectionService inspections, FruitCountService fruitCounts,
            ReportService reports, TimelineService timelines, DisasterEventService disasters, DemoClock clock,
            InspectionCaseInput inputs, AiClient ai, ObjectMapper mapper, PlatformTransactionManager transactions) {
        this.documents = documents;
        this.inspections = inspections;
        this.fruitCounts = fruitCounts;
        this.reports = reports;
        this.timelines = timelines;
        this.disasters = disasters;
        this.clock = clock;
        this.inputs = inputs;
        this.ai = ai;
        this.mapper = mapper;
        this.writes = new TransactionTemplate(transactions);
    }

    public record Response(Long id, Long inspectionId, Long reportId, int version, JsonNode content,
            OffsetDateTime createdAt, OffsetDateTime confirmedAt) {
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Response create(Long reportId, String key) {
        if (key != null && (key.isBlank() || key.length() > 255)) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "요청 식별자는 1~255자여야 합니다.");
        }
        if (key != null) {
            var prior = documents.findByReportIdAndIdempotencyKey(reportId, key);
            if (prior.isPresent()) {
                return response(prior.get());
            }
        }
        var timeline = timelines.timeline(reportId);
        if (timeline.report().status() != ReportStatus.INSPECTED) {
            throw ApiException.conflict("DOCUMENT_NOT_EDITABLE", "현장조사 결과를 등록한 사건의 초안만 만들 수 있습니다.");
        }
        var inspection = inspections.get(reportId);
        var disaster = disasters.get(timeline.report().disasterEventId());
        ObjectNode content = mapper.createObjectNode();
        content.set("report", mapper.valueToTree(timeline.report()));
        content.put("disasterType", disaster.getDisasterType());
        content.put("disasterOccurredAt", DemoClock.toKst(disaster.getOccurredAt()).toString());
        content.set("inspection", mapper.valueToTree(inspection));
        var estimates = content.putArray("farmerEstimates");
        Set<Long> evidenceIds = new HashSet<>(inspection.evidenceIds());
        timeline.entries().forEach(entry -> {
            var observation = entry.observation();
            estimates.addObject().put("observationId", observation.id())
                    .put("observedAt", observation.observedAt().toString())
                    .put("estimatedDamageAreaM2", observation.estimatedDamageAreaM2())
                    .set("itemEstimates", mapper.valueToTree(inputs.estimates(observation, timeline.report())));
            observation.evidences().forEach(photo -> evidenceIds.add(photo.id()));
        });
        // 조사대장에는 조사자가 확정한 개수만 싣는다. AI 제안값은 과실 카운트 기록에만 남긴다.
        var confirmedCounts = fruitCounts.findConfirmed(reportId);
        var countRows = content.putArray("fruitCounts");
        for (var count : confirmedCounts) {
            countRows.addObject().put("id", count.id()).put("zoneNo", count.zoneNo()).put("treeNo", count.treeNo())
                    .put("damageItemNo", count.damageItemNo())
                    .put("fallenCount", count.confirmed().fallenCount())
                    .put("attachedCount", count.confirmed().attachedCount())
                    .put("fallenRate", count.confirmed().fallenRate())
                    .put("method", countMethod(count))
                    .set("evidenceIds", mapper.valueToTree(count.evidenceIds()));
            evidenceIds.addAll(count.evidenceIds());
        }
        content.set("evidenceIds", mapper.valueToTree(evidenceIds.stream().sorted().toList()));
        content.put("disclaimer", "담당자 검토용 초안입니다.");
        content.putArray("opinion");
        var unconfirmedItems = content.putArray("unconfirmedItems");
        for (var item : inspection.checklistResults()) {
            if (item.value() == null || item.value() == InspectionService.Value.UNABLE_TO_CONFIRM) {
                unconfirmedItems.addObject().put("item_id", item.itemId()).put("label", item.label())
                        .put("reason", item.memo()).put("damage_item_no", item.damageItemNo());
            }
        }
        try {
            var request = inputs.create(timeline, disaster);
            request.put("document_type", "INSPECTION_REGISTER");
            request.set("inspection", inspectionInput(inspection, confirmedCounts, timeline.report()));
            var call = ai.call(AiAgent.DOCUMENT, request);
            var result = call.result();
            Set<String> allowed = new HashSet<>();
            evidenceIds.forEach(id -> allowed.add(id.toString()));
            if (!result.path("opinion").isArray() || !result.path("unconfirmed_items").isArray()
                    || !checkEvidence(result, allowed)) {
                throw new AiCallException("조사 의견의 근거 또는 응답 형식을 확인할 수 없습니다.");
            }
            var opinions = content.putArray("opinion");
            result.path("opinion").forEach(item -> {
                if (!item.path("evidence_ids").isEmpty()) {
                    opinions.add(item);
                }
            });
            result.path("unconfirmed_items").forEach(unconfirmedItems::add);
            content.put("aiSource", call.source().name());
        } catch (AiCallException | UncheckedIOException exception) {
            content.put("analysisError", exception.getMessage());
        }

        return writes.execute(status -> {
            inspections.lockForDocumentUpdate(reportId);
            if (key != null) {
                var prior = documents.findByReportIdAndIdempotencyKey(reportId, key);
                if (prior.isPresent()) {
                    return response(prior.get());
                }
            }
            assertEditable(reportId);
            return save(reportId, inspection.id(), key, content);
        });
    }

    @Transactional(readOnly = true)
    public List<Response> findAll(Long reportId) {
        reports.get(reportId);
        return documents.findAllByReportIdOrderByVersionDesc(reportId).stream().map(this::response).toList();
    }

    @Transactional
    public Response reviseOpinion(Long reportId, Long documentId, List<String> opinions) {
        inspections.lockForDocumentUpdate(reportId);
        assertEditable(reportId);
        Document current = requireLatest(reportId, documentId);
        ObjectNode content = (ObjectNode) mapper.readTree(current.content);
        content.set("officerOpinion", mapper.valueToTree(opinions));
        return save(reportId, current.inspectionId, null, content);
    }

    @Transactional
    public Response confirm(Long reportId, Long documentId) {
        inspections.lockForDocumentUpdate(reportId);
        Document current = requireLatest(reportId, documentId);
        if (current.confirmedAt == null) {
            reports.changeStatus(reportId, ReportStatus.CONFIRMED);
            current.confirmedAt = clock.now();
        }
        return response(current);
    }

    private ObjectNode inspectionInput(InspectionService.Response inspection, List<FruitCountService.Response> counts,
            ReportResponse report) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("inspection_id", inspection.id().toString());
        payload.put("inspected_at", inspection.inspectedAt().toString());
        var itemResults = payload.putArray("item_results");
        for (var result : inspection.itemResults()) {
            var row = itemResults.addObject().put("damage_item_no", result.damageItemNo());
            row.set("inspected_quantity", inputs.quantity(result.inspectedQuantity()));
            row.set("evidence_ids", mapper.valueToTree(result.evidenceIds().stream().map(Object::toString).toList()));
        }
        if (inspection.itemResults().isEmpty() && inspection.inspectedDamageAreaM2() != null && report.damageItems().size() == 1) {
            var row = itemResults.addObject().put("damage_item_no", report.damageItems().getFirst().itemNo());
            row.set("inspected_quantity", inputs.quantity(DamageQuantity.squareMetres(inspection.inspectedDamageAreaM2())));
            row.set("evidence_ids", mapper.valueToTree(inspection.evidenceIds().stream().map(Object::toString).toList()));
        }
        payload.put("damage_scope_note", inspection.damageScopeNote());
        payload.put("relevance_note", inspection.relevanceNote());
        payload.put("notes", inspection.notes());
        payload.put("needs_revision_of_previous", false);
        payload.set("evidence_ids", mapper.valueToTree(inspection.evidenceIds().stream().map(Object::toString).toList()));
        var checklist = payload.putArray("checklist_results");
        for (var item : inspection.checklistResults()) {
            var entry = checklist.addObject().put("item_id", item.itemId()).put("label", item.label())
                    .put("value", item.value() == null ? null : item.value().name())
                    .put("measured_value", item.measuredValue()).put("measured_unit", item.measuredUnit())
                    .put("damage_item_no", item.damageItemNo()).put("memo", item.memo());
            var ids = item.evidenceIds() == null ? List.<Long>of() : item.evidenceIds();
            entry.set("evidence_ids", mapper.valueToTree(ids.stream().map(Object::toString).toList()));
        }
        for (var count : counts) {
            String tree = "%d구역 대표 %d주 ".formatted(count.zoneNo(), count.treeNo());
            countResult(checklist, count, "FALLEN", tree + "낙과 수", count.confirmed().fallenCount(),
                    List.of(count.groundEvidenceId()));
            countResult(checklist, count, "ATTACHED", tree + "착과 수", count.confirmed().attachedCount(),
                    List.of(count.frontEvidenceId(), count.backEvidenceId()));
        }
        return payload;
    }

    private void countResult(ArrayNode checklist, FruitCountService.Response count, String kind, String label, int value,
            List<Long> evidenceIds) {
        checklist.addObject().put("item_id", "FC-" + count.id() + "-" + kind).put("label", label)
                .put("value", InspectionService.Value.CONFIRMED.name())
                .put("measured_value", value).put("measured_unit", "개")
                .put("damage_item_no", count.damageItemNo()).put("memo", countMethod(count))
                .set("evidence_ids", mapper.valueToTree(evidenceIds.stream().map(Object::toString).toList()));
    }

    private static String countMethod(FruitCountService.Response count) {
        return "CONFIRM_MEASUREMENT".equals(count.nextAction()) ? "조사자 확인 (사진 카운트 보조)" : "조사자 직접 입력";
    }

    private boolean checkEvidence(JsonNode result, Set<String> allowed) {
        if (!result.path("evidence_ids").isArray()
                || result.path("evidence_ids").valueStream().anyMatch(id -> !allowed.contains(id.asString("")))) {
            return false;
        }
        return result.path("opinion").valueStream().allMatch(item ->
                item.path("evidence_ids").isArray()
                        && item.path("evidence_ids").valueStream().allMatch(id -> allowed.contains(id.asString(""))));
    }

    private void assertEditable(Long reportId) {
        if (reports.get(reportId).getStatus() != ReportStatus.INSPECTED) {
            throw ApiException.conflict("DOCUMENT_NOT_EDITABLE", "현장조사를 등록한 사건의 초안만 편집할 수 있습니다.");
        }
    }

    private Document requireLatest(Long reportId, Long documentId) {
        Document latest = documents.findFirstByReportIdOrderByVersionDesc(reportId)
                .orElseThrow(() -> ApiException.notFound("조사대장", documentId));
        if (!latest.id.equals(documentId)) {
            throw ApiException.conflict("DOCUMENT_NOT_LATEST", "최신 조사대장 버전을 사용해야 합니다.");
        }
        return latest;
    }

    private Response save(Long reportId, Long inspectionId, String key, JsonNode content) {
        Document row = new Document();
        row.reportId = reportId;
        row.inspectionId = inspectionId;
        row.version = documents.findFirstByReportIdOrderByVersionDesc(reportId).map(doc -> doc.version + 1).orElse(1);
        row.idempotencyKey = key;
        row.content = content.toString();
        row.createdAt = clock.now();
        return response(documents.save(row));
    }

    private Response response(Document row) {
        return new Response(row.id, row.inspectionId, row.reportId, row.version, mapper.readTree(row.content),
                DemoClock.toKst(row.createdAt), DemoClock.toKst(row.confirmedAt));
    }
}
