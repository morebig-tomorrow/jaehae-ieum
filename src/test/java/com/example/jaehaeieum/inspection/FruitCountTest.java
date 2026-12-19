package com.example.jaehaeieum.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** 가짜 AI Service로 과실 카운트 계약(v0.10 초안)의 요청·응답과 제안값·확정값 분리를 확인한다. */
@SpringBootTest(properties = {"jaehae.storage.local-dir=build/test-uploads", "test.ai.fixture=false"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FruitCountTest {
    enum Mode { COUNT, RETAKE, NOT_FOUND, WRONG_PHOTO }

    static final ObjectMapper JSON = new ObjectMapper();
    static final Map<String, JsonNode> REQUESTS = new ConcurrentHashMap<>();
    static final AtomicInteger CALLS = new AtomicInteger();
    static volatile Mode mode;
    static final HttpServer AI = startStub();

    @DynamicPropertySource
    static void aiUrl(DynamicPropertyRegistry registry) {
        registry.add("jaehae.ai.base-url", () -> "http://127.0.0.1:" + AI.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        AI.stop(0);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired DemoClock clock;
    @Autowired ReportService reports;
    @Autowired InspectionService inspections;

    @BeforeEach
    void reset() {
        clock.setNow(OffsetDateTime.parse("2026-12-13T09:00:00+09:00"));
        CALLS.set(0);
        mode = Mode.COUNT;
    }

    @Test
    void 제안값과_확정값을_따로_저장하고_조사대장에는_확정값만_넘긴다() throws Exception {
        long reportId = inProgress();
        String path = "/api/reports/" + reportId;
        List<Long> photos = photos();

        JsonNode counted = body(count(reportId, 3, photos).andExpect(status().isCreated()));
        assertThat(counted.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(counted.path("nextAction").asString()).isEqualTo("CONFIRM_MEASUREMENT");
        assertThat(counted.path("suggestion").path("fallen_count").asInt()).isEqualTo(18);
        assertThat(counted.path("suggestion").path("counter").path("engine").asString()).isEqualTo("LLM_VISION");
        assertThat(counted.path("confirmed").isNull()).isTrue();

        JsonNode request = REQUESTS.get("/ai/fruit-count");
        assertThat(request.path("count_id").asString()).isEqualTo(counted.path("id").asString());
        assertThat(request.path("report_id").asString()).startsWith("JEJU-2026-");
        assertThat(request.path("damage_item_no").asInt()).isEqualTo(1);
        assertThat(request.path("sample")).isEqualTo(JSON.readTree("{\"zone_no\":3,\"tree_no\":3}"));
        assertThat(request.path("facility_name").asString()).isEqualTo("노지감귤");
        assertThat(request.path("growth_stage").asString()).isEqualTo("수확기");
        assertThat(request.path("photos").valueStream().map(p -> p.path("evidence_id").asString() + p.path("target").asString()
                + p.path("side").asString("-")).toList())
                .containsExactly(photos.get(0) + "TREEFRONT", photos.get(1) + "TREEBACK", photos.get(2) + "GROUND-");
        assertThat(request.path("photos").get(0).path("image_url").asString()).startsWith("data:image/jpeg;base64,");
        assertThat(request.toString()).doesNotContain("farmer-secret", "가상리");

        // 같은 요청은 다시 세지 않는다.
        assertThat(body(count(reportId, 3, photos)).path("id")).isEqualTo(counted.path("id"));
        assertThat(CALLS).hasValue(1);

        String countPath = path + "/fruit-counts/" + counted.path("id").asLong();
        confirm(countPath, 18, 100).andExpect(status().isOk());
        JsonNode confirmed = body(confirm(countPath, 20, 100).andExpect(status().isOk()));
        assertThat(confirmed.path("confirmed").path("fallenCount").asInt()).isEqualTo(20);
        assertThat(confirmed.path("confirmed").path("fallenRate").decimalValue()).isEqualByComparingTo("16.7");
        assertThat(confirmed.path("suggestion")).isEqualTo(counted.path("suggestion"));

        // 확정하지 않은 제안값은 조사대장에 나오지 않는다.
        count(reportId, 4, photos()).andExpect(status().isCreated());
        mvc.perform(get(path + "/fruit-counts")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        record(path, "[]").andExpect(status().isCreated());
        JsonNode content = body(mvc.perform(post(path + "/documents")).andExpect(status().isCreated())).path("content");
        assertThat(content.path("fruitCounts").size()).isEqualTo(1);
        assertThat(content.path("fruitCounts").get(0).path("fallenCount").asInt()).isEqualTo(20);
        assertThat(content.path("fruitCounts").get(0).path("method").asString()).isEqualTo("조사자 확인 (사진 카운트 보조)");
        assertThat(content.path("evidenceIds").valueStream().map(JsonNode::asLong).toList()).containsAll(photos);
        assertThat(content.path("opinion").size()).isEqualTo(1);
        assertThat(content.has("analysisError")).isFalse();

        JsonNode checklist = REQUESTS.get("/ai/document").path("inspection").path("checklist_results");
        assertThat(checklist.valueStream().map(item -> item.path("label").asString() + "=" + item.path("measured_value").asInt()
                + item.path("measured_unit").asString() + item.path("evidence_ids").valueStream().map(JsonNode::asString).toList()).toList())
                .containsExactly("3구역 대표 3주 낙과 수=20개[" + photos.get(2) + "]",
                        "3구역 대표 3주 착과 수=100개[" + photos.get(0) + ", " + photos.get(1) + "]");

        confirm(countPath, 1, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSPECTION_NOT_IN_PROGRESS"));
    }

    @Test
    void 다시_찍으면_개수를_비워_두고_같은_나무는_마지막_확정값을_쓴다() throws Exception {
        long reportId = inProgress();
        String path = "/api/reports/" + reportId;
        List<Long> photos = photos();
        mode = Mode.RETAKE;
        JsonNode retake = body(count(reportId, 3, photos).andExpect(status().isCreated()));
        assertThat(retake.path("nextAction").asString()).isEqualTo("RETAKE_PHOTOS");
        assertThat(retake.path("suggestion").path("fallen_count").isNull()).isTrue();
        // 다시 찍기 전에 직접 센 값도 확정할 수 있다.
        confirm(path + "/fruit-counts/" + retake.path("id").asLong(), 5, 50).andExpect(status().isOk());

        // 잘 나온 두 장은 그대로 쓰고 바닥 사진만 다시 찍어 세 장을 보낸다.
        mode = Mode.COUNT;
        JsonNode again = body(count(reportId, 3, List.of(photos.get(0), photos.get(1), upload("INSPECTOR")))
                .andExpect(status().isCreated()));
        assertThat(again.path("id")).isNotEqualTo(retake.path("id"));
        confirm(path + "/fruit-counts/" + again.path("id").asLong(), 0, 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed.fallenRate").isEmpty());

        record(path, "[]").andExpect(status().isCreated());
        mvc.perform(post(path + "/documents")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.content.fruitCounts.length()").value(1))
                .andExpect(jsonPath("$.content.fruitCounts[0].id").value(again.path("id").asLong()));
    }

    @Test
    void AI가_실패하면_직접_입력하고_확정_전에는_다시_요청할_수_있다() throws Exception {
        long reportId = inProgress();
        String path = "/api/reports/" + reportId;
        List<Long> photos = photos();
        for (Mode failure : List.of(Mode.NOT_FOUND, Mode.WRONG_PHOTO)) {
            mode = failure;
            count(reportId, 3, photos).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andExpect(jsonPath("$.nextAction").value("MANUAL_INPUT"))
                    .andExpect(jsonPath("$.suggestion").isEmpty())
                    .andExpect(jsonPath("$.errorMessage").isNotEmpty());
        }
        assertThat(CALLS).hasValue(2);
        long countId = body(mvc.perform(get(path + "/fruit-counts"))).get(0).path("id").asLong();
        confirm(path + "/fruit-counts/" + countId, 12, 88).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestion").isEmpty())
                .andExpect(jsonPath("$.confirmed.fallenRate").value(12.0));

        mode = Mode.COUNT;
        count(reportId, 3, photos).andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(CALLS).hasValue(2);
        record(path, "[]").andExpect(status().isCreated());
        mvc.perform(post(path + "/documents")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.content.fruitCounts[0].method").value("조사자 직접 입력"));
    }

    @Test
    void 잘못된_요청은_AI를_부르지_않는다() throws Exception {
        long reportId = inProgress();
        List<Long> photos = photos();
        count(reportId, 3, photos).andExpect(status().isCreated());
        CALLS.set(0);

        rejected(count(reportId, 3, List.of(photos.get(0), photos.get(0), photos.get(2))), 400, "DUPLICATE_EVIDENCE");
        rejected(count(reportId, 4, photos), 400, "INVALID_INSPECTION_EVIDENCE");
        rejected(count(reportId, 3, List.of(photos.get(0), photos.get(1), upload("FARMER"))), 400, "INVALID_INSPECTION_EVIDENCE");
        rejected(count(reportId, 3, List.of(photos.get(0), photos.get(1), 999_999L)), 404, "NOT_FOUND");
        mvc.perform(post("/api/reports/" + reportId + "/fruit-counts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"zoneNo\":0,\"treeNo\":1,\"frontEvidenceId\":1,\"backEvidenceId\":2}"))
                .andExpect(status().isBadRequest());

        long other = inProgress();
        rejected(count(other, 3, photos), 400, "INVALID_INSPECTION_EVIDENCE");
        rejected(record("/api/reports/" + other, photos.toString()), 400, "INVALID_INSPECTION_EVIDENCE");
        long countId = body(mvc.perform(get("/api/reports/" + reportId + "/fruit-counts"))).get(0).path("id").asLong();
        rejected(confirm("/api/reports/" + other + "/fruit-counts/" + countId, 1, 1), 404, "NOT_FOUND");
        confirm("/api/reports/" + reportId + "/fruit-counts/" + countId, -1, 1).andExpect(status().isBadRequest());

        rejected(count(submitted(), 3, photos()), 409, "INSPECTION_NOT_IN_PROGRESS");
        assertThat(CALLS).hasValue(0);
    }

    @Test
    void 같은_요청이_동시에_와도_한_번만_센다() throws Exception {
        long reportId = inProgress();
        List<Long> photos = photos();
        Callable<Long> request = () -> body(count(reportId, 3, photos).andExpect(status().isCreated())).path("id").asLong();
        try (var pool = Executors.newFixedThreadPool(4)) {
            var ids = pool.invokeAll(List.of(request, request, request, request)).stream().map(future -> {
                try {
                    return future.get();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }).distinct().toList();
            assertThat(ids).hasSize(1);
        }
        assertThat(CALLS).hasValue(1);
    }

    private long submitted() throws Exception {
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).path("id").asLong();
        long id = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "farmer-secret", "location": "가상리", "region": "남원읍",
                 "cropType": "노지감귤", "damageItems":[{"itemNo":1,"facilityName":"노지감귤","totalAreaM2":3300}],
                 "observedAt": "2026-12-07T08:00:00+09:00"}
                """.formatted(disasterId))).andExpect(status().isCreated())).path("report").path("id").asLong();
        mvc.perform(post("/api/reports/" + id + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\":\"가상 사례\"}")).andExpect(status().isOk());
        return id;
    }

    private long inProgress() throws Exception {
        long id = submitted();
        reports.changeStatus(id, ReportStatus.ASSIGNED);
        inspections.start(id);
        return id;
    }

    private List<Long> photos() throws Exception {
        return List.of(upload("INSPECTOR"), upload("INSPECTOR"), upload("INSPECTOR"));
    }

    private long upload(String source) throws Exception {
        return body(mvc.perform(multipart("/api/evidences")
                .file(new MockMultipartFile("file", "tree.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .param("source", source)).andExpect(status().isCreated())).path("id").asLong();
    }

    private ResultActions count(long reportId, int tree, List<Long> photos) throws Exception {
        return mvc.perform(post("/api/reports/" + reportId + "/fruit-counts").contentType(MediaType.APPLICATION_JSON).content("""
                {"zoneNo":3,"treeNo":%d,"damageItemNo":1,"growthStage":"수확기",
                 "frontEvidenceId":%d,"backEvidenceId":%d,"groundEvidenceId":%d}
                """.formatted(tree, photos.get(0), photos.get(1), photos.get(2))));
    }

    private ResultActions confirm(String path, int fallen, int attached) throws Exception {
        return mvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fallenCount\":%d,\"attachedCount\":%d}".formatted(fallen, attached)));
    }

    private ResultActions record(String path, String evidenceIds) throws Exception {
        return mvc.perform(post(path + "/inspections").contentType(MediaType.APPLICATION_JSON)
                .content("{\"inspectorName\":\"가상 조사자\",\"checklistResults\":[],\"evidenceIds\":" + evidenceIds + "}"));
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(task -> {
                Thread thread = new Thread(task);
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                JsonNode request = JSON.readTree(exchange.getRequestBody().readAllBytes());
                REQUESTS.put(path, request);
                int status = 200;
                String response = "{\"success\":false,\"errors\":[]}";
                if (path.equals("/ai/fruit-count")) {
                    CALLS.incrementAndGet();
                    if (mode == Mode.NOT_FOUND) {
                        status = 404;
                    } else {
                        response = fruitCount(request);
                    }
                } else if (path.equals("/ai/document")) {
                    JsonNode ids = request.path("inspection").path("checklist_results").path(0).path("evidence_ids");
                    response = """
                            {"success":true,"mode":"live","next_action":"AWAIT_OFFICER_REVIEW","errors":[],"result":{
                              "opinion":[{"text":"낙과를 확인함","basis":"FIELD_CONFIRMED","evidence_ids":%s}],
                              "unconfirmed_items":[],"evidence_ids":%s,"disclaimer":"초안"}}""".formatted(ids, ids);
                }
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String fruitCount(JsonNode request) {
        boolean retake = mode == Mode.RETAKE;
        ObjectNode root = JSON.createObjectNode().put("success", true).put("mode", "live")
                .put("next_action", retake ? "RETAKE_PHOTOS" : "CONFIRM_MEASUREMENT");
        root.putArray("errors");
        ObjectNode result = root.putObject("result");
        result.set("sample", request.path("sample"));
        var photos = result.putArray("photos");
        for (JsonNode photo : request.path("photos")) {
            boolean bad = retake && photo.path("target").asString().equals("GROUND");
            photos.addObject().put("evidence_id", mode == Mode.WRONG_PHOTO ? "0" : photo.path("evidence_id").asString())
                    .put("status", bad ? "RETAKE" : "SUITABLE").put("message", bad ? "바닥이 모두 보이게 찍어 주세요." : null);
        }
        if (retake) {
            result.putNull("fallen_count").putNull("attached_count").putNull("fallen_rate");
        } else {
            result.put("fallen_count", 18).put("attached_count", 112).put("fallen_rate", 13.8);
        }
        result.putObject("counter").put("engine", "LLM_VISION").put("version", "test");
        result.putArray("notes").add("사진에 보이는 면만 센 제안값입니다.");
        return root.toString();
    }
}
