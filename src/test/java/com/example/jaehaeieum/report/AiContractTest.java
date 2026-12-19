package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.ai.AiSource;
import com.example.jaehaeieum.analysis.AiAnalysisRepository;
import com.example.jaehaeieum.disaster.DisasterEvent;
import com.example.jaehaeieum.disaster.DisasterEventRepository;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.inspection.InspectionPlanService;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 가짜 AI Service를 띄워 백엔드가 보내는 요청과 응답 처리가 AI 신고·사진 확인 계약에 맞는지 확인한다.
 */
@SpringBootTest(properties = {"jaehae.storage.local-dir=build/test-uploads", "test.ai.fixture=false"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AiContractTest {

    static final Map<String, String> REQUESTS = new ConcurrentHashMap<>();
    static final AtomicInteger CALLS = new AtomicInteger();
    static final AtomicBoolean FAIL_NEXT_REVIEW = new AtomicBoolean();
    static final byte[] SUITABLE = {1, 2, 3};
    static final byte[] BLURRY = {9, 9, 9};
    static final String BLURRY_BASE64 = "CQkJ";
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
    DisasterEventRepository disasters;

    @Autowired
    InspectionPlanService plans;

    @Autowired
    AiAnalysisRepository analyses;

    @Test
    void 검토_요청과_v09_응답을_연동하고_조사_계획에_넘긴다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long photo = upload(SUITABLE, "CLOSE_UP", 4);
        JsonNode created = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "farmer-secret", "location": "서귀포시 남원읍 가상리 7",
                 "latitude": 33.28123, "longitude": 126.70456,
                 "region": "남원읍", "damageItems": [
                    {"itemNo": 1, "facilityName": "노지감귤", "totalAreaM2": 3300,
                     "reportedQuantity": {"value": 1000, "unit": "㎡"}},
                    {"itemNo": 4, "facilityName": "감귤 묘목", "reportedQuantity": {"value": 3, "unit": "주"}}],
                 "observedAt": "2026-12-07T08:00:00+09:00", "symptoms": ["과피 상처"], "evidenceIds": [%d]}"""
                .formatted(hailId(), photo))).andExpect(status().isCreated()));
        long reportId = created.get("report").get("id").asLong();

        // 첫 검토는 AI가 success=false로 답한다. FAILED로 남고, 같은 입력으로 다시 부르면 재실행된다.
        FAIL_NEXT_REVIEW.set(true);
        JsonNode failed = review(reportId);
        assertThat(failed.get("status").asString()).isEqualTo("FAILED");
        assertThat(failed.get("errorMessage").asString()).contains("LLM_TIMEOUT");
        JsonNode review = review(reportId);
        assertThat(review.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(review.get("source").asString()).isEqualTo("LIVE");
        assertThat(review.get("nextAction").asString()).isEqualTo("READY_TO_SUBMIT");

        long analysisId = review.path("id").asLong();
        assertThat(analyses.findById(analysisId).orElseThrow().getDedupKey()).startsWith("LIVE:REVIEW:v09:");
        JsonNode analyzed = review.path("result").path("photos").path(0);
        assertThat(analyzed.path("evidence_id").asString()).isEqualTo(String.valueOf(photo));
        assertThat(analyzed.path("status").asString()).isEqualTo("SUITABLE");
        assertThat(review(reportId).path("id").asLong()).isEqualTo(analysisId);

        JsonNode reviewRequest = lastRequest("/ai/review");
        assertThat(reviewRequest.path("required_subjects").valueStream().map(JsonNode::asString))
                .containsExactly("CLOSE_UP", "WHOLE_TREE", "FIELD_OVERVIEW");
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
        // 주소와 좌표는 보내지 않는다.
        assertThat(reviewRequest.toString()).doesNotContain("farmer-secret", "33.28123", "126.70456", "latitude");
        JsonNode observation = reviewRequest.get("observation");
        assertThat(observation.get("observation_id").isString()).isTrue();
        assertThat(observation.has("estimated_damage_area_m2")).isFalse();
        assertThat(observation.has("item_estimates")).isFalse();
        assertThat(observation.get("symptoms").get(0).asString()).isEqualTo("과피 상처");
        JsonNode evidence = observation.get("evidences").get(0);
        assertThat(evidence.get("evidence_id").asString()).isEqualTo(String.valueOf(photo));
        assertThat(evidence.get("image_url").asString()).isEqualTo("data:image/jpeg;base64,AQID");
        assertThat(evidence.has("photo_analysis")).isFalse();
        assertThat(evidence.get("subject").asString()).isEqualTo("CLOSE_UP");
        assertThat(evidence.path("damage_item_no").asInt()).isEqualTo(4);
        assertThat(evidence.get("source").asString()).isEqualTo("FARMER");

        submit(reportId);
        JsonNode planRequest = lastRequest("/ai/plan");
        assertThat(planRequest.path("review_result")).isEqualTo(review.path("result"));
        assertThat(planRequest.has("temporal_results")).isFalse();

        // 추가 관찰은 저장하되, AI 계약에서 빠진 FOLLOW_UP 관찰과 item_estimates는 보내지 않는다.
        clock.advanceDays(4);
        mvc.perform(post("/api/reports/" + reportId + "/observations").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"observedAt": "2026-12-11T08:30:00+09:00",
                         "itemEstimates": [{"itemNo": 4, "reportedQuantity": {"value": 5, "unit": "주"}}]}
                        """)).andExpect(status().isCreated());
        plans.refresh(reportId);
        JsonNode observations = lastRequest("/ai/plan").path("observations");
        assertThat(observations.size()).isEqualTo(1);
        assertThat(observations.path(0).path("observation_type").asString()).isEqualTo("INITIAL");
        assertThat(observations.path(0).has("item_estimates")).isFalse();
        assertThat(REQUESTS.keySet()).containsOnly("/ai/review", "/ai/plan");
    }

    @Test
    void 다시_찍은_사진만_새로_분석하고_이전_사진과_이력은_보존한다() throws Exception {
        long kept = upload(SUITABLE, "CLOSE_UP", null);
        long blurry = upload(BLURRY, "WHOLE_TREE", null);
        long reportId = draft(hailId(), kept, blurry);

        JsonNode first = review(reportId);
        assertThat(first.path("nextAction").asString()).isEqualTo("RETAKE_PHOTOS");
        assertThat(first.path("result").path("photos").path(1).path("status").asString()).isEqualTo("RETAKE");

        // 대체한 사진은 초안에서 빠지고, 같은 요청을 다시 보내도 결과가 같다.
        long retaken = upload(SUITABLE, "WHOLE_TREE", null);
        for (int attempt = 0; attempt < 2; attempt++) {
            JsonNode updated = body(replace(reportId, List.of(retaken), List.of(blurry)).andExpect(status().isOk()));
            assertThat(evidenceIds(updated.path("initialObservation"))).containsExactly(kept, retaken);
        }

        // 남은 사진은 이전 분석을 그대로 넘기고 이미지를 생략한다. 새 사진만 이미지를 보낸다.
        JsonNode second = review(reportId);
        assertThat(second.path("nextAction").asString()).isEqualTo("READY_TO_SUBMIT");
        assertThat(ids(second.path("evidenceIds"))).containsExactly(kept, retaken);
        JsonNode sent = lastRequest("/ai/review").path("observation").path("evidences");
        assertThat(sent.size()).isEqualTo(2);
        assertThat(sent.path(0).path("photo_analysis")).isEqualTo(first.path("result").path("photos").path(0));
        assertThat(sent.path(0).has("image_url")).isFalse();
        assertThat(sent.path(1).path("evidence_id").asString()).isEqualTo(String.valueOf(retaken));
        assertThat(sent.path(1).has("photo_analysis")).isFalse();
        assertThat(sent.path(1).path("image_url").asString()).startsWith("data:image/jpeg;base64,");

        // 이전 사진의 파일·기록과 첫 분석은 그대로 남는다.
        mvc.perform(get("/api/evidences/" + blurry)).andExpect(status().isOk())
                .andExpect(jsonPath("$.observationId").isNotEmpty());
        mvc.perform(get("/api/evidences/" + blurry + "/content")).andExpect(status().isOk())
                .andExpect(content().bytes(BLURRY));
        JsonNode entry = body(mvc.perform(get("/api/reports/" + reportId + "/timeline"))).path("entries").path(0);
        assertThat(evidenceIds(entry.path("observation"))).containsExactly(kept, retaken);
        assertThat(entry.path("analyses").size()).isEqualTo(2);
        assertThat(entry.path("analyses").path(0).path("result")).isEqualTo(first.path("result"));
        assertThat(ids(entry.path("analyses").path(0).path("evidenceIds"))).containsExactly(kept, blurry);
    }

    @Test
    void 촬영_대상이_다른_이전_분석은_재사용하지_않는다() throws Exception {
        long photo = upload(SUITABLE, "CLOSE_UP", null);
        long reportId = draft(hailId(), photo);
        long analysisId = review(reportId).path("id").asLong();
        var stored = analyses.findById(analysisId).orElseThrow();
        stored.complete(stored.getResultJson().replace("CLOSE_UP", "WHOLE_TREE"), "READY_TO_SUBMIT",
                AiSource.LIVE, clock.now());
        analyses.save(stored);
        edit(reportId, "{\"description\": \"설명 추가\"}").andExpect(status().isOk());

        assertThat(review(reportId).path("id").asLong()).isNotEqualTo(analysisId);
        JsonNode sent = lastRequest("/ai/review").path("observation").path("evidences").path(0);
        assertThat(sent.has("photo_analysis")).isFalse();
        assertThat(sent.has("image_url")).isTrue();
    }

    @Test
    void 실패한_검토가_있어도_마지막으로_끝난_분석을_재사용한다() throws Exception {
        long photo = upload(SUITABLE, "CLOSE_UP", null);
        long reportId = draft(hailId(), photo);
        review(reportId);
        edit(reportId, "{\"description\": \"설명 추가\"}").andExpect(status().isOk());
        FAIL_NEXT_REVIEW.set(true);
        assertThat(review(reportId).path("status").asString()).isEqualTo("FAILED");

        assertThat(review(reportId).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(lastRequest("/ai/review").path("observation").path("evidences").path(0).has("photo_analysis"))
                .isTrue();
    }

    @Test
    void 다시_찍기_권장은_신고_제출을_막지_않는다() throws Exception {
        long reportId = draft(hailId(), upload(BLURRY, "CLOSE_UP", null));
        assertThat(review(reportId).path("nextAction").asString()).isEqualTo("RETAKE_PHOTOS");
        submit(reportId);
    }

    @Test
    void 대체된_사진이나_이전_형식의_검토는_조사_계획에_보내지_않는다() throws Exception {
        // 대체한 뒤 재검토 없이 제출하면 이전 사진의 검토가 최신인 것처럼 전달되면 안 된다.
        long blurry = upload(BLURRY, "CLOSE_UP", null);
        long replacedReport = draft(hailId(), blurry);
        review(replacedReport);
        replace(replacedReport, List.of(upload(SUITABLE, "CLOSE_UP", null)), List.of(blurry))
                .andExpect(status().isOk());
        submit(replacedReport);
        assertThat(lastRequest("/ai/plan").has("review_result")).isFalse();

        // photos가 없는 v0.8 결과는 v0.9 조사 계획 요청에서 거절되므로 이력으로만 남긴다.
        long legacyReport = draft(hailId(), upload(SUITABLE, "CLOSE_UP", null));
        var stored = analyses.findById(review(legacyReport).path("id").asLong()).orElseThrow();
        stored.complete("{\"evidence_quality\":[]}", "READY_TO_SUBMIT", AiSource.LIVE, clock.now());
        analyses.save(stored);
        submit(legacyReport);
        assertThat(lastRequest("/ai/plan").path("report").path("report_id").asString()).startsWith("JEJU-");
        assertThat(lastRequest("/ai/plan").has("review_result")).isFalse();
    }

    @Test
    void 잘못된_사진_대체는_거절하고_초안을_바꾸지_않는다() throws Exception {
        long photo = upload(SUITABLE, "CLOSE_UP", null);
        long second = upload(SUITABLE, "WHOLE_TREE", null);
        long reportId = draft(hailId(), photo, second);
        long othersPhoto = upload(SUITABLE, "CLOSE_UP", null);
        draft(hailId(), othersPhoto);
        long unattached = upload(SUITABLE, "CLOSE_UP", null);
        long fresh = upload(SUITABLE, "CLOSE_UP", null);

        rejected(replace(reportId, List.of(fresh), List.of(othersPhoto)), 400, "EVIDENCE_NOT_IN_DRAFT");
        rejected(replace(reportId, List.of(fresh), List.of(unattached)), 400, "EVIDENCE_NOT_IN_DRAFT");
        rejected(replace(reportId, List.of(fresh), List.of(999_999L)), 404, "NOT_FOUND");
        rejected(replace(reportId, List.of(fresh, photo), List.of(photo)), 400, "INVALID_REPLACEMENT");
        // 새 사진 없이 빼거나, 이미 있는 사진을 새 사진처럼 보내면 사진이 줄어든다.
        rejected(replace(reportId, List.of(), List.of(photo)), 400, "REPLACEMENT_REQUIRED");
        rejected(replace(reportId, List.of(second), List.of(photo)), 400, "REPLACEMENT_REQUIRED");
        rejected(replace(reportId, List.of(fresh), List.of(photo, second)), 400, "REPLACEMENT_REQUIRED");
        // 새 사진을 연결할 수 없으면 대체도 함께 취소된다.
        rejected(replace(reportId, List.of(othersPhoto), List.of(photo)), 409, "EVIDENCE_ALREADY_ATTACHED");
        edit(reportId, "{\"evidenceIds\": [%d], \"replacedEvidenceIds\": [null]}".formatted(fresh))
                .andExpect(status().isBadRequest());
        assertThat(currentPhotos(reportId)).containsExactly(photo, second);

        replace(reportId, List.of(fresh), List.of(photo)).andExpect(status().isOk());
        rejected(replace(reportId, List.of(unattached), List.of(photo)), 409, "EVIDENCE_REPLACED");
        rejected(edit(reportId, "{\"evidenceIds\": [%d]}".formatted(photo)), 409, "EVIDENCE_REPLACED");
        assertThat(currentPhotos(reportId)).containsExactly(second, fresh);

        submit(reportId);
        rejected(replace(reportId, List.of(unattached), List.of(fresh)), 409, "REPORT_ALREADY_SUBMITTED");
        assertThat(currentPhotos(reportId)).containsExactly(second, fresh);
    }

    @Test
    void 같은_사진을_동시에_대체하면_하나만_반영한다() throws Exception {
        long photo = upload(SUITABLE, "CLOSE_UP", null);
        long reportId = draft(hailId(), photo);
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            long fresh = upload(SUITABLE, "CLOSE_UP", null);
            requests.add(() -> replace(reportId, List.of(fresh), List.of(photo)).andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(requests.size())) {
            for (var result : pool.invokeAll(requests)) statuses.add(result.get());
        }
        assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409, 409);
        assertThat(currentPhotos(reportId)).hasSize(1).doesNotContain(photo);
    }

    /** 웹 disaster-forms.ts의 photoDefaults와 같은 값·순서여야 한다. */
    @ParameterizedTest
    @CsvSource({
            "HAIL, CLOSE_UP WHOLE_TREE FIELD_OVERVIEW",
            "STRONG_WIND, DAMAGE_ZONE WHOLE_TREE FIELD_OVERVIEW",
            "FLOODING, DAMAGE_ZONE FIELD_OVERVIEW CLOSE_UP",
            "HEAVY_RAIN, DAMAGE_ZONE FIELD_OVERVIEW CLOSE_UP",
            "COLD_DAMAGE, CLOSE_UP WHOLE_TREE FIELD_OVERVIEW",
            "OTHER, CLOSE_UP WHOLE_TREE FIELD_OVERVIEW"})
    void 재해_유형별_필요_촬영_대상을_보낸다(String type, String expected) throws Exception {
        long disasterId = disasters.save(new DisasterEvent(type, "가상 재해",
                OffsetDateTime.parse("2026-12-06T12:00:00+09:00"), OffsetDateTime.parse("2026-12-16T23:59:59+09:00")))
                .getId();
        review(draft(disasterId, upload(SUITABLE, "CLOSE_UP", null)));
        assertThat(lastRequest("/ai/review").path("required_subjects").valueStream().map(JsonNode::asString))
                .containsExactly(expected.split(" "));
    }

    @Test
    void 사진을_등록할_때는_AI를_부르지_않고_사진_확인_API는_없다() throws Exception {
        int calls = CALLS.get();
        upload(SUITABLE, "CLOSE_UP", null);
        mvc.perform(multipart("/api/evidences/check")
                .file(new MockMultipartFile("file", "a.jpg", "image/jpeg", SUITABLE))
                .param("disasterEventId", "1").param("subject", "CLOSE_UP"))
                .andExpect(status().is4xxClientError());
        assertThat(CALLS.get()).isEqualTo(calls);
    }

    private long hailId() {
        return disasters.findAll().stream().filter(d -> d.getName().contains("우박")).findFirst().orElseThrow().getId();
    }

    private long upload(byte[] bytes, String subject, Integer damageItemNo) throws Exception {
        var request = multipart("/api/evidences").file(new MockMultipartFile("file", "a.jpg", "image/jpeg", bytes))
                .param("subject", subject);
        if (damageItemNo != null) request.param("damageItemNo", damageItemNo.toString());
        return body(mvc.perform(request).andExpect(status().isCreated())).get("id").asLong();
    }

    private long draft(long disasterId, Long... photos) throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        return body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "farmer-retake", "location": "서귀포시 남원읍 가상리 8",
                 "region": "남원읍", "cropType": "노지감귤", "observedAt": "2026-12-07T08:00:00+09:00",
                 "evidenceIds": %s}""".formatted(disasterId, List.of(photos)))).andExpect(status().isCreated()))
                .path("report").path("id").asLong();
    }

    private JsonNode review(long reportId) throws Exception {
        return body(mvc.perform(post("/api/reports/" + reportId + "/review")).andExpect(status().isOk()))
                .path("analysis");
    }

    private void submit(long reportId) throws Exception {
        mvc.perform(post("/api/reports/" + reportId + "/submit")).andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("SUBMITTED"));
    }

    private ResultActions edit(long reportId, String json) throws Exception {
        return mvc.perform(patch("/api/reports/" + reportId).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions replace(long reportId, List<Long> added, List<Long> replaced) throws Exception {
        return edit(reportId, "{\"evidenceIds\": %s, \"replacedEvidenceIds\": %s}".formatted(added, replaced));
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private List<Long> currentPhotos(long reportId) throws Exception {
        return evidenceIds(body(mvc.perform(get("/api/reports/" + reportId))).path("initialObservation"));
    }

    private static List<Long> evidenceIds(JsonNode observation) {
        return observation.path("evidences").valueStream().map(photo -> photo.path("id").asLong()).toList();
    }

    private static List<Long> ids(JsonNode array) {
        return array.valueStream().map(JsonNode::asLong).toList();
    }

    private JsonNode lastRequest(String path) {
        return mapper.readTree(REQUESTS.get(path));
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
                CALLS.incrementAndGet();
                String response = "/ai/review".equals(path) ? reviewResponse(request)
                        : "{\"success\": false, \"errors\": []}";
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

    /** AI 계약 v0.9의 사진별 판정을 흉내 낸다. 넘겨받은 분석은 그대로 쓰고, 흐린 사진은 다시 찍게 한다. */
    private static String reviewResponse(String body) {
        if (FAIL_NEXT_REVIEW.getAndSet(false)) {
            return """
                    {"success": false, "report_id": null, "result": null, "next_action": "MANUAL_INPUT",
                     "errors": [{"code": "LLM_TIMEOUT", "message": "분석 시간이 초과되었습니다.", "field": null}],
                     "mode": "live"}""";
        }
        ObjectMapper json = new ObjectMapper();
        ObjectNode response = json.createObjectNode().put("success", true).put("report_id", "x").put("mode", "live");
        response.putArray("errors");
        ObjectNode result = response.putObject("result");
        for (String field : List.of("observed_damage", "satisfied_evidence", "missing_evidence", "guidance", "review_items")) {
            result.putArray(field);
        }
        result.put("farmer_message", "신고 내용을 확인해 주세요.").putObject("consistency")
                .put("status", "UNCLEAR").put("explanation", "현장 확인이 필요합니다.");
        var photos = result.putArray("photos");
        boolean retake = false;
        for (JsonNode evidence : json.readTree(body).path("observation").path("evidences")) {
            ObjectNode photo;
            if (evidence.has("photo_analysis")) {
                photo = ((ObjectNode) evidence.path("photo_analysis").deepCopy()).put("reused", true);
            } else {
                boolean blurry = evidence.path("image_url").asString().endsWith(BLURRY_BASE64);
                photo = json.createObjectNode().put("evidence_id", evidence.path("evidence_id").asString())
                        .put("subject", evidence.path("subject").asString())
                        .put("status", blurry ? "RETAKE" : "SUITABLE").put("focus", blurry ? "POOR" : "GOOD")
                        .put("subject_match", "MATCH").put("crop_identifiable", "GOOD")
                        .put("brightness", "GOOD").put("coverage", "GOOD")
                        .put("message", blurry ? "초점을 맞춰 다시 찍어 주세요." : null).put("reused", false);
                photo.putArray("findings");
                var issues = photo.putArray("issues");
                if (blurry) issues.add("FOCUS");
            }
            retake |= "RETAKE".equals(photo.path("status").asString());
            photos.add(photo);
        }
        return response.put("next_action", retake ? "RETAKE_PHOTOS" : "READY_TO_SUBMIT").toString();
    }
}
