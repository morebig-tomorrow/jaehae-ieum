package com.example.jaehaeieum.supplement;

import java.io.UncheckedIOException;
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
import com.example.jaehaeieum.inspection.InspectionCaseInput;
import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.ObservationType;
import com.example.jaehaeieum.observation.TimelineService;
import com.example.jaehaeieum.observation.dto.ObservationResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Component
class SupplementDraftListener {

    private static final Logger log = LoggerFactory.getLogger(SupplementDraftListener.class);
    private final TimelineService timelines;
    private final DisasterEventService disasters;
    private final InspectionCaseInput inputs;
    private final SupplementService supplements;
    private final AiClient ai;
    private final ObjectMapper mapper;

    SupplementDraftListener(TimelineService timelines, DisasterEventService disasters, InspectionCaseInput inputs,
            SupplementService supplements, AiClient ai, ObjectMapper mapper) {
        this.timelines = timelines;
        this.disasters = disasters;
        this.inputs = inputs;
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
            request.set("report", inputs.report(timeline.report(), disaster));
            request.set("initial_observation", inputs.observation(initial, timeline.report()));
            request.set("current_observation", inputs.observation(current, timeline.report()));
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
}
