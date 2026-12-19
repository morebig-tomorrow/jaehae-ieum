package com.example.jaehaeieum.inspection;

import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.evidence.EvidenceService;
import java.util.List;

import com.example.jaehaeieum.observation.ItemEstimate;
import com.example.jaehaeieum.observation.ObservationType;
import com.example.jaehaeieum.observation.dto.ObservationResponse;
import com.example.jaehaeieum.observation.dto.TimelineResponse;
import com.example.jaehaeieum.report.dto.ReportResponse;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.DamageQuantity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** 조사 계획과 조사대장이 함께 쓰는 AI 입력. AI 계약 v0.6부터 추가 관찰(FOLLOW_UP)은 보내지 않는다. */
@Component
public class InspectionCaseInput {
    private final ObjectMapper mapper;
    private final EvidenceService evidenceService;

    public InspectionCaseInput(ObjectMapper mapper, EvidenceService evidenceService) {
        this.mapper = mapper;
        this.evidenceService = evidenceService;
    }

    public ObjectNode create(TimelineResponse timeline, DisasterEvent disaster) {
        ObjectNode request = mapper.createObjectNode();
        request.set("report", report(timeline.report(), disaster));
        var observations = request.putArray("observations");
        timeline.entries().stream().map(entry -> entry.observation())
                .filter(observation -> observation.observationType() == ObservationType.INITIAL)
                .forEach(observation -> observations.add(observation(observation)));
        return request;
    }

    private ObjectNode report(ReportResponse report, DisasterEvent disaster) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("report_id", report.reportNumber());
        payload.put("disaster_event_id", disaster.getId().toString());
        payload.put("disaster_type", disaster.getDisasterType());
        payload.put("disaster_name", disaster.getName());
        payload.put("disaster_occurred_at", DemoClock.toKst(disaster.getOccurredAt()).toLocalDate().toString());
        payload.put("reported_at", report.reportedAt() == null ? null : report.reportedAt().toString());
        payload.put("region", report.region());
        var items = payload.putArray("damage_items");
        for (var item : report.damageItems()) {
            items.addObject().put("item_no", item.itemNo()).put("facility_name", item.facilityName())
                    .put("total_area_m2", item.totalAreaM2()).set("reported_quantity", quantity(item.reportedQuantity()));
        }
        return payload;
    }

    private ObjectNode observation(ObservationResponse observation) {
        ObjectNode node = mapper.createObjectNode();
        node.put("observation_id", observation.id().toString());
        node.put("observation_type", observation.observationType().name());
        node.put("observed_at", observation.observedAt() == null ? null : observation.observedAt().toString());
        node.put("submitted_at", observation.submittedAt() == null ? null : observation.submittedAt().toString());
        node.put("description", observation.description());
        node.set("symptoms", mapper.valueToTree(observation.symptoms()));
        var evidence = node.putArray("evidences");
        observation.evidences().forEach(item -> evidence.add(photo(item.id())));
        return node;
    }

    /** 조사대장에 적는 추가 관찰의 항목별 신고인 추정값. AI에는 보내지 않는다. */
    public List<ItemEstimate> estimates(ObservationResponse observation, ReportResponse report) {
        if (observation.observationType() == ObservationType.FOLLOW_UP && observation.itemEstimates().isEmpty()
                && observation.estimatedDamageAreaM2() != null && report.damageItems().size() == 1) {
            return List.of(new ItemEstimate(report.damageItems().getFirst().itemNo(),
                    DamageQuantity.squareMetres(observation.estimatedDamageAreaM2())));
        }
        return observation.itemEstimates();
    }

    public JsonNode quantity(DamageQuantity quantity) {
        return quantity == null ? mapper.getNodeFactory().nullNode()
                : mapper.createObjectNode().put("value", quantity.value()).put("unit", quantity.unit());
    }

    private ObjectNode photo(Long id) {
        var photo = evidenceService.get(id);
        ObjectNode node = mapper.createObjectNode();
        node.put("evidence_id", id.toString());
        node.put("image_url", evidenceService.toDataUrl(photo));
        node.put("captured_at", photo.getCapturedAt() == null ? null : photo.getCapturedAt().toString());
        node.put("subject", photo.getSubject().name());
        node.put("source", photo.getSource().name());
        node.put("damage_item_no", photo.getDamageItemNo());
        return node;
    }
}
