package com.example.jaehaeieum.inspection;

import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.observation.dto.ObservationResponse;
import com.example.jaehaeieum.observation.dto.TimelineResponse;
import com.example.jaehaeieum.report.dto.ReportResponse;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Builds the v0.2 AI input shared by planning and register generation. */
@Component
public class InspectionCaseInput {
    private final ObjectMapper mapper;
    private final EvidenceService evidenceService;

    public InspectionCaseInput(ObjectMapper mapper, EvidenceService evidenceService) {
        this.mapper = mapper;
        this.evidenceService = evidenceService;
    }

    public ObjectNode create(TimelineResponse timeline, DisasterEvent disaster) {
        ReportResponse report = timeline.report();
        ObjectNode request = mapper.createObjectNode();
        ObjectNode payload = request.putObject("report");
        payload.put("report_id", report.reportNumber());
        payload.put("disaster_event_id", disaster.getId().toString());
        payload.put("disaster_type", disaster.getDisasterType().toString());
        payload.put("disaster_occurred_at", disaster.getOccurredAt().toLocalDate().toString());
        payload.put("reported_at", report.reportedAt().toString());
        payload.put("region", report.region());
        payload.put("crop_type", report.cropType());
        payload.put("cultivation_area_m2", report.cultivationAreaM2());
        payload.put("initial_damage_area_m2", report.initialDamageAreaM2());

        var observations = request.putArray("observations");
        for (var entry : timeline.entries()) {
            ObservationResponse observation = entry.observation();
            ObjectNode node = observations.addObject();
            node.put("observation_id", observation.id().toString());
            node.put("observation_type", observation.observationType().name());
            node.put("observed_at", observation.observedAt().toString());
            node.put("submitted_at", observation.submittedAt().toString());
            node.put("description", observation.description());
            node.put("estimated_damage_area_m2", observation.estimatedDamageAreaM2());
            node.set("symptoms", mapper.valueToTree(observation.symptoms()));
            var evidence = node.putArray("evidences");
            observation.evidences().forEach(item -> evidence.add(photo(item.id())));
        }
        return request;
    }

    private ObjectNode photo(Long id) {
        var photo = evidenceService.get(id);
        ObjectNode node = mapper.createObjectNode();
        node.put("evidence_id", id.toString());
        node.put("image_url", evidenceService.toDataUrl(photo));
        node.put("captured_at", photo.getCapturedAt() == null ? null : photo.getCapturedAt().toString());
        node.put("subject", photo.getSubject().name());
        node.put("source", photo.getSource().name());
        return node;
    }
}
