package com.example.jaehaeieum.supplement;

import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiCallException;
import com.example.jaehaeieum.ai.AiClient;
import com.example.jaehaeieum.analysis.SupplementRecommendedEvent;
import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.evidence.EvidenceResponse;
import com.example.jaehaeieum.evidence.EvidenceService;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.ObservationType;
import com.example.jaehaeieum.observation.TimelineService;
import com.example.jaehaeieum.observation.dto.ObservationResponse;
import com.example.jaehaeieum.report.dto.ReportResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Component
class SupplementDraftListener {

    private static final Logger log = LoggerFactory.getLogger(SupplementDraftListener.class);
    private final TimelineService timelines;
    private final DisasterEventService disasters;
    private final EvidenceService evidenceService;
    private final SupplementService supplements;
    private final AiClient ai;
    private final ObjectMapper mapper;

    SupplementDraftListener(TimelineService timelines, DisasterEventService disasters, EvidenceService evidenceService,
            SupplementService supplements, AiClient ai, ObjectMapper mapper) {
        this.timelines = timelines;
        this.disasters = disasters;
        this.evidenceService = evidenceService;
        this.supplements = supplements;
        this.ai = ai;
        this.mapper = mapper;
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void createDraft(SupplementRecommendedEvent event) {
        if (supplements.exists(event.analysisId())) {
            return;
        }

        var timeline = timelines.timeline(event.reportId());
        var initial = timeline.entries().stream().map(entry -> entry.observation())
                .filter(observation -> observation.observationType() == ObservationType.INITIAL)
                .findFirst().orElseThrow();
        var currentEntry = timeline.entries().stream()
                .filter(entry -> entry.observation().id().equals(event.observationId()))
                .findFirst().orElseThrow();
        var current = currentEntry.observation();
        var temporal = currentEntry.analyses().stream()
                .filter(analysis -> analysis.id().equals(event.analysisId()))
                .findFirst().orElseThrow();

        DisasterEvent disaster = disasters.get(timeline.report().disasterEventId());
        ObjectNode draft = mapper.createObjectNode();
        draft.set("report", mapper.valueToTree(timeline.report()));
        draft.set("initialObservation", mapper.valueToTree(initial));
        draft.set("currentObservation", mapper.valueToTree(current));
        draft.put("disasterType", disaster.getDisasterType());
        draft.put("disasterOccurredAt", DemoClock.toKst(disaster.getOccurredAt()).toLocalDate().toString());

        try {
            ObjectNode request = mapper.createObjectNode().put("document_type", "SUPPLEMENT_REQUEST");
            request.set("report", reportInput(timeline.report(), disaster));
            request.set("initial_observation", observationInput(initial));
            request.set("current_observation", observationInput(current));
            request.set("temporal_result", temporal.result());

            var response = ai.call(AiAgent.DOCUMENT, request);
            draft.set("aiOpinion", checkedOpinion(response.result(), initial, current));
            draft.put("aiSource", response.source().name());
            draft.put("nextAction", response.nextAction());
        } catch (AiCallException | ApiException | UncheckedIOException error) {
            log.warn("보완 요청서 초안 생성 실패 (analysisId={}): {}", event.analysisId(), error.getMessage());
            draft.putNull("aiOpinion");
            draft.putNull("aiSource");
            draft.put("nextAction", "MANUAL_INPUT");
        }

        supplements.saveDraft(event, draft);
    }

    private ObjectNode reportInput(ReportResponse report, DisasterEvent disaster) {
        return mapper.createObjectNode()
                .put("report_id", report.reportNumber())
                .put("disaster_event_id", report.disasterEventId().toString())
                .put("disaster_type", disaster.getDisasterType())
                .put("disaster_occurred_at", DemoClock.toKst(disaster.getOccurredAt()).toLocalDate().toString())
                .put("reported_at", iso(report.reportedAt()))
                .put("region", report.region())
                .put("crop_type", report.cropType())
                .put("cultivation_area_m2", report.cultivationAreaM2())
                .put("initial_damage_area_m2", report.initialDamageAreaM2());
    }

    private ObjectNode observationInput(ObservationResponse observation) {
        ObjectNode node = mapper.createObjectNode()
                .put("observation_id", observation.id().toString())
                .put("observation_type", observation.observationType().name())
                .put("observed_at", iso(observation.observedAt()))
                .put("submitted_at", iso(observation.submittedAt()))
                .put("description", observation.description())
                .put("estimated_damage_area_m2", observation.estimatedDamageAreaM2());
        var symptoms = node.putArray("symptoms");
        observation.symptoms().forEach(symptoms::add);

        var evidences = node.putArray("evidences");
        for (EvidenceResponse evidence : observation.evidences()) {
            evidences.addObject()
                    .put("evidence_id", evidence.id().toString())
                    .put("image_url", evidenceService.toDataUrl(evidenceService.get(evidence.id())))
                    .put("captured_at", iso(evidence.capturedAt()))
                    .put("subject", evidence.subject().name())
                    .put("source", evidence.source().name());
        }
        return node;
    }

    private ObjectNode checkedOpinion(JsonNode result, ObservationResponse initial, ObservationResponse current) {
        Set<String> allowedIds = new HashSet<>();
        initial.evidences().forEach(evidence -> allowedIds.add(evidence.id().toString()));
        current.evidences().forEach(evidence -> allowedIds.add(evidence.id().toString()));

        if (!result.path("opinion").isArray()) {
            throw new AiCallException("보완 요청서 의견 형식이 올바르지 않습니다.");
        }
        ObjectNode output = mapper.createObjectNode();
        output.put("change_summary", result.path("change_summary").asString(null));
        output.put("recommendation", result.path("recommendation").asString(null));
        output.put("disclaimer", result.path("disclaimer").asString(null));
        output.set("evidence_ids", checkedIds(result.path("evidence_ids"), allowedIds));
        var opinions = output.putArray("opinion");
        for (JsonNode opinion : result.path("opinion")) {
            ObjectNode item = opinions.addObject()
                    .put("text", opinion.path("text").asString(null))
                    .put("basis", opinion.path("basis").asString(null));
            item.set("evidence_ids", checkedIds(opinion.path("evidence_ids"), allowedIds));
        }
        return output;
    }

    private JsonNode checkedIds(JsonNode ids, Set<String> allowedIds) {
        if (!ids.isArray()) {
            throw new AiCallException("보완 요청서 근거 사진 형식이 올바르지 않습니다.");
        }
        for (JsonNode id : ids) {
            if (!allowedIds.contains(id.asString())) {
                throw new AiCallException("보완 요청서에 요청하지 않은 근거 사진이 있습니다.");
            }
        }
        return ids;
    }

    private static String iso(OffsetDateTime dateTime) {
        return dateTime == null ? null : dateTime.toString();
    }
}
