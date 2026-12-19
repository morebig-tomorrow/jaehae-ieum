package com.example.jaehaeieum.ai;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI Service가 준비되기 전 병렬 개발용 고정 응답. 시연 사례(노지감귤 우박)에 맞췄다.
 * 요청에 들어온 증거 ID를 그대로 근거로 쓰고, 면적이나 증가율 같은 수치는 만들지 않는다.
 */
@Component
public class MockAiResponder {

    private final ObjectMapper mapper;

    public MockAiResponder(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public ObjectNode respond(AiAgent agent, ObjectNode request) {
        return switch (agent) {
            case REVIEW -> review(request);
            case TEMPORAL -> temporal(request);
            case PLAN -> plan();
            case DOCUMENT -> document(request);
            case MONITOR -> monitor();
        };
    }

    private ObjectNode review(ObjectNode request) {
        List<Long> ids = evidenceIds(request.path("evidences"));
        ObjectNode result = mapper.createObjectNode();
        result.putArray("missing_fields");
        ArrayNode observed = result.putArray("observed_damage");
        if (!ids.isEmpty()) {
            observed.addObject()
                    .put("evidence_id", ids.get(0))
                    .put("observation", "과피 표면에 우박 충격으로 보이는 상처가 관찰됨");
        }
        result.put("evidence_quality", ids.isEmpty() ? "UNKNOWN" : ids.size() >= 3 ? "GOOD" : "POOR");
        result.put("consistency", "UNKNOWN");
        ArrayNode missing = result.putArray("missing_evidence");
        if (ids.size() < 3) {
            missing.add("농지 전경 사진");
            missing.add("피해 범위를 보여주는 사진");
        }
        ArrayNode guidance = result.putArray("guidance");
        guidance.add("농지 입구에서 경작지 전체가 보이게 촬영해 주세요.");
        guidance.add("피해 과실과 정상 과실이 함께 보이게 가까이 촬영해 주세요.");
        result.putArray("review_items").add("신고 면적은 농민 추정값이며 현장 확인이 필요합니다.");
        return result;
    }

    private ObjectNode temporal(ObjectNode request) {
        List<Long> previous = evidenceIds(request.path("previous_observation").path("evidences"));
        List<Long> current = evidenceIds(request.path("current_observation").path("evidences"));
        ObjectNode result = mapper.createObjectNode();
        ArrayNode added = result.putArray("new_observations");
        if (!current.isEmpty()) {
            added.addObject().put("evidence_id", current.get(0)).put("observation", "과피 변색과 부패 의심 증상이 관찰됨");
        }
        if (current.size() > 1) {
            added.addObject().put("evidence_id", current.get(1)).put("observation", "나무 아래 낙과가 관찰됨");
        }
        ArrayNode persistent = result.putArray("persistent_observations");
        if (!previous.isEmpty()) {
            persistent.addObject().put("evidence_id", previous.get(0)).put("observation", "과피 상처가 이어서 관찰됨");
        }
        result.put("comparability", previous.isEmpty() || current.isEmpty() ? "UNKNOWN" : "SAME");
        ArrayNode all = result.putArray("evidence_ids");
        previous.forEach(all::add);
        current.forEach(all::add);
        ArrayNode uncertainty = result.putArray("uncertainty");
        uncertainty.add("촬영 거리와 각도가 달라 피해 범위 변화를 수치로 비교할 수 없습니다.");
        uncertainty.add("부패 여부는 현장 확인이 필요합니다.");
        result.putArray("review_items").add("농민 추정 면적 변경은 현장 측정으로 확인해야 합니다.");
        result.put("supplement_recommended", !current.isEmpty());
        return result;
    }

    private ObjectNode plan() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode checklist = result.putArray("checklist");
        checklist.add("최초 신고 구역과 추가 피해 구역의 경계 확인");
        checklist.add("과피 상처, 변색, 부패, 낙과 여부 확인");
        checklist.add("피해 면적 실측");
        result.put("complexity", "MEDIUM");
        result.put("estimated_minutes", 60);
        result.putArray("priority_reason").add("최초 신고 이후 추가 피해가 기록됨");
        return result;
    }

    private ObjectNode document(ObjectNode request) {
        ObjectNode result = mapper.createObjectNode();
        result.putObject("fields");
        result.put("opinion_draft", "제출된 사진에서 관찰된 현상을 정리한 초안입니다. 수치는 현장 확인값으로 채워야 합니다.");
        ArrayNode ids = result.putArray("evidence_ids");
        evidenceIds(request.path("evidences")).forEach(ids::add);
        return result;
    }

    private ObjectNode monitor() {
        ObjectNode result = mapper.createObjectNode();
        result.put("monitoring_required", true);
        result.put("reason", "우박 피해 과실은 며칠 뒤 변색과 부패가 나타날 수 있습니다.");
        ArrayNode checkpoints = result.putArray("checkpoints");
        checkpoints.addObject().put("day", 3).putArray("tasks").add("기존 과실 상태 확인");
        checkpoints.addObject().put("day", 5).putArray("tasks").add("동일 농지 전경, 추가 증상 확인");
        return result;
    }

    private static List<Long> evidenceIds(JsonNode evidences) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode evidence : evidences) {
            JsonNode id = evidence.get("evidence_id");
            if (id != null && id.canConvertToLong()) {
                ids.add(id.asLong());
            }
        }
        return ids;
    }
}
