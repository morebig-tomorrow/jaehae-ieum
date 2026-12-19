package com.example.jaehaeieum.ai;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * AI Service가 준비되기 전 병렬 개발용 고정 응답. 결과 모양은 AI 응답 계약을 따르고, 내용은 시연 사례(노지감귤 우박)에 맞췄다.
 * 요청에 들어온 ID만 근거로 쓰고, 면적 증가율 같은 수치는 만들지 않는다.
 */
public class FixtureAiClient extends AiClient {

    private final ObjectMapper mapper;

    public FixtureAiClient(AiProperties properties, ObjectMapper mapper) {
        super(properties, mapper);
        this.mapper = mapper;
    }

    public record Response(ObjectNode result, String nextAction) {
    }

    @Override
    public AiCallResult call(AiAgent agent, ObjectNode request) {
        Response response = respond(agent, request);
        return new AiCallResult(response.result(), response.nextAction(), List.of(), AiSource.LIVE);
    }

    private Response respond(AiAgent agent, ObjectNode request) {
        return switch (agent) {
            case REVIEW -> review(request);
            case TEMPORAL -> throw new AssertionError("시점 비교는 더 이상 AI를 부르지 않는다");
            case PLAN -> plan(request);
            case DOCUMENT -> document(request);
            case FRUIT_COUNT -> throw new AssertionError("과실 카운트는 FruitCountTest에서 확인한다");
        };
    }

    private Response review(ObjectNode request) {
        JsonNode evidences = request.path("observation").path("evidences");
        List<String> ids = ids(evidences);
        Set<String> subjects = subjects(evidences);
        ObjectNode result = mapper.createObjectNode();

        ArrayNode observed = result.putArray("observed_damage");
        if (!ids.isEmpty()) {
            finding(observed.addObject(), "과피 상처", "과피 표면에 우박 충격으로 보이는 상처가 관찰됨", "SUSPECTED", "AI_PHOTO",
                    List.of(ids.get(0)));
        }
        ArrayNode photos = result.putArray("photos");
        for (JsonNode e : evidences) {
            ObjectNode photo = photos.addObject().put("evidence_id", e.path("evidence_id").asString())
                    .put("subject", e.path("subject").asString()).put("subject_match", "MATCH")
                    .put("crop_identifiable", "GOOD").put("focus", "GOOD").put("brightness", "GOOD")
                    .put("coverage", "GOOD").put("status", "SUITABLE").putNull("message")
                    .put("reused", e.has("photo_analysis"));
            photo.putArray("issues");
            photo.putArray("findings");
        }
        ObjectNode consistency = result.putObject("consistency");
        consistency.put("status", "UNCLEAR");
        consistency.put("explanation", "사진만으로 신고 면적과의 일치 여부를 판단할 수 없습니다.");
        consistency.putArray("evidence_ids");

        ArrayNode satisfied = result.putArray("satisfied_evidence");
        ArrayNode missing = result.putArray("missing_evidence");
        ArrayNode guidance = result.putArray("guidance");
        for (JsonNode required : request.path("required_subjects")) {
            String subject = required.asString();
            if (subjects.contains(subject)) {
                ArrayNode matched = satisfied.addObject().put("type", subject).put("label", label(subject))
                        .putArray("evidence_ids");
                for (JsonNode e : evidences) {
                    if (subject.equals(e.path("subject").asString(""))) matched.add(e.path("evidence_id").asString());
                }
            } else {
                missing.addObject().put("type", subject).put("label", label(subject))
                        .put("reason", label(subject) + " 사진이 없습니다.").putNull("damage_item_no");
                guidance.addObject().put("target", subject).put("instruction", instruction(subject)).putNull("damage_item_no");
            }
        }
        result.put("farmer_message", missing.isEmpty()
                ? "필요한 사진이 갖춰졌습니다. 제출할 수 있습니다."
                : "사진을 더 찍어 주시면 확인이 빨라집니다. 촬영이 어렵다면 사유를 적고 그대로 제출해도 됩니다.");
        ArrayNode reviewItems = result.putArray("review_items");
        reviewItem(reviewItems.addObject(), "피해 면적 실측", "신고 면적은 농민 추정값입니다.", ids);
        return new Response(result, missing.isEmpty() ? "READY_TO_SUBMIT" : "REQUEST_MORE_EVIDENCE");
    }

    private Response plan(ObjectNode request) {
        ObjectNode result = mapper.createObjectNode();
        result.put("history_summary", "최초 신고 이후 추가 피해가 기록된 사건입니다.");
        ArrayNode checklist = result.putArray("checklist");
        checklistItem(checklist, "C-01", "농지·작물 일치", "MATCH");
        checklistItem(checklist, "C-02", "재해 관련성", "MATCH");
        var items = request.path("report").path("damage_items");
        if (items.isEmpty()) {
            checklistItem(checklist, "C-03", "실제 피해물량 측정", "MEASUREMENT");
        }
        for (var item : items) {
            int number = item.path("item_no").asInt();
            checklistItem(checklist, "C-03-%02d".formatted(number), "실제 피해물량 측정", "MEASUREMENT");
            ((ObjectNode) checklist.get(checklist.size() - 1)).put("damage_item_no", number);
        }
        checklistItem(checklist, "C-04", "현장 사진", "PHOTO");
        checklistItem(checklist, "S-01", "변색·부패 과실 확인", "PHENOMENON");
        result.put("complexity", "MEDIUM");
        result.put("complexity_reason", "추가 피해 확인 항목이 있습니다.");
        result.put("estimated_minutes", 60);
        result.putArray("priority_reasons").addObject().put("type", "NEEDS_CONFIRMATION")
                .put("description", "최초 신고 이후 추가 피해가 기록되었습니다.").putArray("evidence_ids");
        return new Response(result, "READY_FOR_ALLOCATION");
    }

    private Response document(ObjectNode request) {
        ObjectNode result = mapper.createObjectNode();
        result.putArray("opinion").addObject().put("text", "사진에서 과피 상처가 관찰됩니다.")
                .put("basis", "PHOTO_OBSERVED").putArray("evidence_ids");
        result.putArray("unconfirmed_items");
        result.putArray("evidence_ids");
        result.put("disclaimer", "이 문서는 AI가 만든 초안이며 공식 피해 판정이 아닙니다.");
        return new Response(result, "AWAIT_OFFICER_REVIEW");
    }

    private static void finding(ObjectNode node, String phenomenon, String description, String certainty,
            String source, List<String> evidenceIds) {
        node.put("phenomenon", phenomenon).put("description", description).put("certainty", certainty)
                .put("source", source);
        ArrayNode ids = node.putArray("evidence_ids");
        evidenceIds.forEach(ids::add);
    }

    private static void reviewItem(ObjectNode node, String item, String reason, List<String> evidenceIds) {
        node.put("item", item).put("reason", reason);
        ArrayNode ids = node.putArray("evidence_ids");
        evidenceIds.forEach(ids::add);
    }

    private static void checklistItem(ArrayNode checklist, String id, String label, String inputType) {
        checklist.addObject().put("item_id", id).put("category", id.startsWith("C") ? "COMMON" : "CASE")
                .put("label", label).put("input_type", inputType).put("reason", label + " 확인 필요")
                .putArray("evidence_ids");
    }

    private static String label(String subject) {
        return switch (subject) {
            case "CLOSE_UP" -> "피해 부위 근접";
            case "FIELD_OVERVIEW" -> "농지 전경";
            default -> subject;
        };
    }

    private static String instruction(String subject) {
        return switch (subject) {
            case "CLOSE_UP" -> "피해 과실과 정상 과실이 함께 보이게 가까이 촬영해 주세요.";
            case "FIELD_OVERVIEW" -> "농지 입구에서 경작지 전체가 보이게 촬영해 주세요.";
            default -> "피해가 잘 보이게 촬영해 주세요.";
        };
    }

    private static List<String> ids(JsonNode evidences) {
        List<String> ids = new ArrayList<>();
        for (JsonNode e : evidences) {
            String id = e.path("evidence_id").asString("");
            if (!id.isEmpty()) ids.add(id);
        }
        return ids;
    }

    private static Set<String> subjects(JsonNode evidences) {
        Set<String> subjects = new LinkedHashSet<>();
        for (JsonNode e : evidences) {
            subjects.add(e.path("subject").asString("UNKNOWN"));
        }
        return subjects;
    }
}
