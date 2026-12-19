package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.AiAnalysisRepository;
import com.example.jaehaeieum.evidence.EvidenceRepository;
import com.example.jaehaeieum.analysis.SupplementRecommendedEvent;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 가짜 AI Service를 띄워 백엔드가 보내는 요청과 응답 처리가 AI 신고·사진 확인 계약에 맞는지 확인한다.
 */
@SpringBootTest(properties = {"jaehae.storage.local-dir=build/test-uploads", "test.ai.fixture=false"})
@AutoConfigureMockMvc
@RecordApplicationEvents
@Import(TestcontainersConfiguration.class)
class AiContractTest {

    static final Map<String, String> REQUESTS = new ConcurrentHashMap<>();
    static final AtomicInteger REVIEW_CALLS = new AtomicInteger();
    static final HttpServer AI = startStub();

    @DynamicPropertySource
    static void aiUrl(DynamicPropertyRegistry registry) {
        registry.add("jaehae.ai.base-url", () -> "http://127.0.0.1:" + AI.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        AI.stop(0);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    DemoClock clock;

    @Autowired
    ApplicationEvents events;

    @Autowired
    ReportRepository reports;

    @Autowired
    EvidenceRepository evidences;

    @Autowired
    AiAnalysisRepository analyses;

    @Test
    void v05_요청과_v08_검토_응답을_연동한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        long photo = body(mvc.perform(multipart("/api/evidences")
                .file(new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .param("subject", "CLOSE_UP").param("damageItemNo", "4"))).get("id").asLong();
        String createBody = """
                {"disasterEventId": %d, "farmerId": "farmer-secret", "location": "서귀포시 남원읍 가상리 7",
                 "region": "남원읍", "damageItems": [
                    {"itemNo": 1, "facilityName": "노지감귤", "totalAreaM2": 3300,
                     "reportedQuantity": {"value": 1000, "unit": "㎡"}},
                    {"itemNo": 4, "facilityName": "감귤 묘목", "reportedQuantity": {"value": 3, "unit": "주"}}],
                 "observedAt": "2026-12-07T08:00:00+09:00", "symptoms": ["과피 상처"], "evidenceIds": [%d]}"""
                .formatted(disasterId, photo);
        JsonNode created = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(createBody)));
        long reportId = created.get("report").get("id").asLong();
        long initialId = created.get("initialObservation").get("id").asLong();

        // 첫 검토는 AI가 success=false로 답한다. FAILED로 남고, 같은 입력으로 다시 부르면 재실행된다.
        JsonNode failed = body(mvc.perform(post("/api/reports/" + reportId + "/review")).andExpect(status().isOk()));
        assertThat(failed.get("analysis").get("status").asString()).isEqualTo("FAILED");
        assertThat(failed.get("analysis").get("errorMessage").asString()).contains("LLM_TIMEOUT");
        JsonNode review = body(mvc.perform(post("/api/reports/" + reportId + "/review")));
        assertThat(review.get("analysis").get("status").asString()).isEqualTo("COMPLETED");
        assertThat(review.get("analysis").get("source").asString()).isEqualTo("LIVE");
        assertThat(review.get("analysis").get("nextAction").asString()).isEqualTo("READY_TO_SUBMIT");

        long analysisId = review.path("analysis").path("id").asLong();
        var stored = analyses.findById(analysisId).orElseThrow();
        assertThat(stored.getDedupKey()).startsWith("LIVE:REVIEW:v08:");
        JsonNode result = review.path("analysis").path("result");
        assertThat(result.path("guidance").path(0).path("target").asString()).isEqualTo("WHOLE_TREE");
        assertThat(result.path("guidance").path(0).path("damage_item_no").asInt()).isEqualTo(4);
        assertThat(result.path("evidence_quality").path(0).path("note").isNull()).isTrue();
        assertThat(result.path("evidence_quality").path(0).path("overall").asString()).isEqualTo("GOOD");
        assertThat(result.path("evidence_quality").path(0).path("coverage").asString()).isEqualTo("POOR");
        mvc.perform(post("/api/reports/" + reportId + "/review")).andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.id").value(analysisId));

        JsonNode reviewRequest = mapper.readTree(REQUESTS.get("/ai/review"));
        JsonNode report = reviewRequest.get("report");
        assertThat(report.get("report_id").asString()).isEqualTo("DRAFT-" + reportId);
        assertThat(report.get("disaster_occurred_at").asString()).isEqualTo("2026-12-06");
        assertThat(report.get("region").asString()).isEqualTo("남원읍");
        assertThat(report.has("location")).isFalse();
        assertThat(report.has("crop_type")).isFalse();
        assertThat(report.has("cultivation_area_m2")).isFalse();
        assertThat(report.has("initial_damage_area_m2")).isFalse();
        assertThat(report.path("disaster_name").asString()).contains("우박");
        assertThat(report.path("damage_items").path(1).path("item_no").asInt()).isEqualTo(4);
        assertThat(report.path("damage_items").path(1).path("reported_quantity").path("unit").asString())
                .isEqualTo("주");
        assertThat(reviewRequest.toString()).doesNotContain("farmer-secret");
        JsonNode observation = reviewRequest.get("observation");
        assertThat(observation.get("observation_id").isString()).isTrue();
        assertThat(observation.has("estimated_damage_area_m2")).isFalse();
        assertThat(observation.path("item_estimates").isArray()).isTrue();
        assertThat(observation.get("symptoms").get(0).asString()).isEqualTo("과피 상처");
        JsonNode evidence = observation.get("evidences").get(0);
        assertThat(evidence.get("evidence_id").asString()).isEqualTo(String.valueOf(photo));
        assertThat(evidence.get("image_url").asString()).isEqualTo("data:image/jpeg;base64,AQID");
        assertThat(evidence.get("subject").asString()).isEqualTo("CLOSE_UP");
        assertThat(evidence.path("damage_item_no").asInt()).isEqualTo(4);
        assertThat(evidence.get("source").asString()).isEqualTo("FARMER");

        ObjectNode legacy = (ObjectNode) result.deepCopy();
        var guidance = (tools.jackson.databind.node.ArrayNode) legacy.path("guidance");
        guidance.addObject().put("target", "감귤나무 전체").put("damage_item_no", 4).put("instruction", "이전 안내");
        guidance.addObject().put("target", "WHOLE_TREE").put("damage_item_no", 1).put("instruction", "다른 항목 안내");
        stored.complete(legacy.toString(), "READY_TO_SUBMIT", AiSource.LIVE, clock.now());
        analyses.save(stored);

        mvc.perform(post("/api/reports/" + reportId + "/submit")).andExpect(status().isOk());
        JsonNode forwarded = mapper.readTree(REQUESTS.get("/ai/plan")).path("review_result").path("guidance");
        assertThat(forwarded).isEqualTo(result.path("guidance"));
        assertThat(analyses.findById(analysisId).orElseThrow().getResultJson()).contains("감귤나무 전체");

        clock.advanceDays(4);
        long followUpId = body(mvc.perform(post("/api/reports/" + reportId + "/observations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"observedAt": "2026-12-11T08:30:00+09:00",
                         "itemEstimates": [{"itemNo": 4, "reportedQuantity": {"value": 5, "unit": "주"}}]}
                        """)))
                .get("id").asLong();

        // AI가 mode=live, next_action=CREATE_SUPPLEMENT_DRAFT로 답하면 LIVE로 기록하고 보완 권장 이벤트를 낸다.
        JsonNode analysis = body(mvc.perform(post("/api/observations/" + followUpId + "/analyze")));
        assertThat(analysis.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(analysis.get("source").asString()).isEqualTo("LIVE");
        assertThat(analysis.get("comparedObservationIds").get(0).asLong()).isEqualTo(initialId);
        assertThat(events.stream(SupplementRecommendedEvent.class).count()).isEqualTo(1);

        JsonNode temporalRequest = mapper.readTree(REQUESTS.get("/ai/temporal"));
        assertThat(temporalRequest.get("report").get("report_id").asString()).startsWith("JEJU-2026-");
        assertThat(temporalRequest.get("report").get("reported_at").asString()).startsWith("2026-12-07T09:00");
        assertThat(temporalRequest.get("previous_observations").size()).isEqualTo(1);
        assertThat(temporalRequest.get("previous_observations").get(0).get("observation_id").asString())
                .isEqualTo(String.valueOf(initialId));
        JsonNode estimate = temporalRequest.path("current_observation").path("item_estimates").path(0);
        assertThat(estimate.path("item_no").asInt()).isEqualTo(4);
        assertThat(estimate.path("reported_quantity").path("value").asInt()).isEqualTo(5);
        assertThat(estimate.path("reported_quantity").path("unit").asString()).isEqualTo("주");
        assertThat(temporalRequest.get("current_observation").get("observation_id").asString())
                .isEqualTo(String.valueOf(followUpId));
    }

    @Test
    void 초안_전_사진_검사는_대상별_결과를_주고_신고를_만들지_않는다() throws Exception {
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        var photo = new MockMultipartFile("file", "preview.jpg", "image/jpeg", new byte[] {1, 2, 3});
        long reportCount = reports.count();
        long evidenceCount = evidences.count();
        long analysisCount = analyses.count();
        int reviewCalls = REVIEW_CALLS.get();

        mvc.perform(multipart("/api/evidences/check").file(photo)
                .param("disasterEventId", String.valueOf(disasterId)).param("subject", "CLOSE_UP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUITABLE"))
                .andExpect(jsonPath("$.message").value("피해 부위가 잘 보여요."));
        JsonNode request = mapper.readTree(REQUESTS.get("/ai/photo-check"));
        assertThat(request.path("check_id").asString()).startsWith("PHOTO-CHECK-");
        assertThat(request.path("disaster_type").asString()).isNotBlank();
        assertThat(request.path("disaster_name").asString()).isNotBlank();
        assertThat(request.path("subject").asString()).isEqualTo("CLOSE_UP");
        assertThat(request.path("image_url").asString()).isEqualTo("data:image/jpeg;base64,AQID");
        assertThat(request.size()).isEqualTo(5);

        mvc.perform(multipart("/api/evidences/check").file(photo)
                .param("disasterEventId", String.valueOf(disasterId)).param("subject", "FIELD_OVERVIEW"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETAKE"))
                .andExpect(jsonPath("$.message").value("밭 전경을 넓게 찍어 주세요."));
        for (String subject : new String[] {"DAMAGE_ZONE", "WHOLE_TREE"}) {
            mvc.perform(multipart("/api/evidences/check").file(photo)
                    .param("disasterEventId", String.valueOf(disasterId)).param("subject", subject))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UNAVAILABLE"));
        }
        for (String subject : new String[] {"OTHER", "UNKNOWN"}) {
            mvc.perform(multipart("/api/evidences/check").file(photo)
                    .param("disasterEventId", String.valueOf(disasterId)).param("subject", subject))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_PHOTO_SUBJECT"));
        }
        assertThat(REVIEW_CALLS.get()).isEqualTo(reviewCalls);
        assertThat(reports.count()).isEqualTo(reportCount);
        assertThat(evidences.count()).isEqualTo(evidenceCount);
        assertThat(analyses.count()).isEqualTo(analysisCount);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/ai/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                REQUESTS.put(path, request);
                String response = switch (path) {
                    case "/ai/photo-check" -> photoPreviewResponse(request);
                    case "/ai/review" -> REVIEW_CALLS.incrementAndGet() == 1
                            ? """
                              {"success": false, "report_id": null, "result": null, "next_action": "MANUAL_INPUT",
                               "errors": [{"code": "LLM_TIMEOUT", "message": "분석 시간이 초과되었습니다.", "field": null}],
                               "mode": "live"}"""
                            : """
                              {"success": true, "report_id": "x", "result": {
                                  "observed_damage": [],
                                  "missing_evidence": [{"type":"WHOLE_TREE","label":"나무 전체","reason":"추가 확인","damage_item_no":4}],
                                  "guidance": [{"target":"WHOLE_TREE","instruction":"나무 전체를 찍어 주세요.","damage_item_no":4}],
                                  "evidence_quality": [{"evidence_id":"%s","crop_identifiable":"GOOD","focus":"GOOD",
                                      "brightness":"GOOD","coverage":"POOR","overall":"GOOD","note":null}]},
                               "next_action": "READY_TO_SUBMIT", "errors": [], "mode": "live"}"""
                                .formatted(new ObjectMapper().readTree(request).path("observation")
                                        .path("evidences").path(0).path("evidence_id").asString());
                    case "/ai/temporal" -> {
                        String firstPrevious = request.replaceAll("(?s).*\"previous_observations\":\\[\\{\"observation_id\":\"(\\d+)\".*", "$1");
                        yield """
                              {"success": true, "report_id": "x",
                               "result": {"compared_observation_ids": ["%s"], "supplement_recommended": false},
                               "next_action": "CREATE_SUPPLEMENT_DRAFT", "errors": [], "mode": "live"}"""
                                .formatted(firstPrevious);
                    }
                    default -> "{\"success\": false, \"errors\": []}";
                };
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
    private static String photoPreviewResponse(String request) {
        JsonNode input = new ObjectMapper().readTree(request);
        if ("DAMAGE_ZONE".equals(input.path("subject").asString())) {
            return """
                    {"success": false, "mode": "live", "result": null, "next_action": "MANUAL_INPUT",
                     "errors": [{"code": "LLM_TIMEOUT", "message": "분석 시간이 초과되었습니다.", "field": null}]}
                    """;
        }
        ObjectNode result = new ObjectMapper().createObjectNode();
        switch (input.path("subject").asString()) {
            case "CLOSE_UP" -> result.put("status", "SUITABLE").put("message", "피해 부위가 잘 보여요.");
            case "FIELD_OVERVIEW" -> result.put("status", "RETAKE").put("message", "밭 전경을 넓게 찍어 주세요.");
            default -> result.put("status", "UNEXPECTED").put("message", "확인할 수 없는 결과");
        }
        return new ObjectMapper().createObjectNode().put("success", true).put("mode", "live")
                .put("report_id", input.path("check_id").asString()).set("result", result).toString();
    }
}
