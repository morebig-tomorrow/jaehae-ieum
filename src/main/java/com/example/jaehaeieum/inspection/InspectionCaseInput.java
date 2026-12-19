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

/** Builds the v0.5 AI input shared by planning and document generation. */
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
        timeline.entries().forEach(entry -> observations.add(observation(entry.observation(), timeline.report())));
        return request;
    }

    public ObjectNode report(ReportResponse report, DisasterEvent disaster) {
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

    public ObjectNode observation(ObservationResponse observation, ReportResponse report) {
        ObjectNode node = mapper.createObjectNode();
        node.put("observation_id", observation.id().toString());
        node.put("observation_type", observation.observationType().name());
        node.put("observed_at", observation.observedAt() == null ? null : observation.observedAt().toString());
        node.put("submitted_at", observation.submittedAt() == null ? null : observation.submittedAt().toString());
        node.put("description", observation.description());
        node.set("symptoms", mapper.valueToTree(observation.symptoms()));
        var estimates = node.putArray("item_estimates");
        for (var estimate : estimates(observation, report)) {
            estimates.addObject().put("item_no", estimate.itemNo())
                    .set("reported_quantity", quantity(estimate.reportedQuantity()));
        }
        var evidence = node.putArray("evidences");
        observation.evidences().forEach(item -> evidence.add(photo(item.id())));
        return node;
    }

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
