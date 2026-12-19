package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.example.jaehaeieum.analysis.SupplementRecommendedEvent;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 가짜 AI Service를 띄워 백엔드가 보내는 요청과 응답 처리가 AI 계약 v0.2에 맞는지 확인한다.
 */
@SpringBootTest(properties = {"jaehae.storage.local-dir=build/test-uploads", "jaehae.ai.mode=http"})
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

    @Test
    void 요청은_v02_형식이고_응답의_mode와_next_action을_기록한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        long photo = body(mvc.perform(multipart("/api/evidences")
                .file(new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .param("subject", "CLOSE_UP"))).get("id").asLong();
        String createBody = """
                {"disasterEventId": %d, "farmerId": "farmer-secret", "location": "서귀포시 남원읍 가상리 7",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300, "initialDamageAreaM2": 1000,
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

        JsonNode reviewRequest = mapper.readTree(REQUESTS.get("/ai/review"));
        JsonNode report = reviewRequest.get("report");
        assertThat(report.get("report_id").asString()).isEqualTo("DRAFT-" + reportId);
        assertThat(report.get("disaster_occurred_at").asString()).isEqualTo("2026-12-06");
        assertThat(report.get("region").asString()).isEqualTo("남원읍");
        assertThat(report.has("location")).isFalse();
        assertThat(reviewRequest.toString()).doesNotContain("farmer-secret");
        JsonNode observation = reviewRequest.get("observation");
        assertThat(observation.get("observation_id").isString()).isTrue();
        assertThat(observation.get("estimated_damage_area_m2").decimalValue()).isEqualByComparingTo("1000");
        assertThat(observation.get("symptoms").get(0).asString()).isEqualTo("과피 상처");
        JsonNode evidence = observation.get("evidences").get(0);
        assertThat(evidence.get("evidence_id").asString()).isEqualTo(String.valueOf(photo));
        assertThat(evidence.get("image_url").asString()).isEqualTo("data:image/jpeg;base64,AQID");
        assertThat(evidence.get("subject").asString()).isEqualTo("CLOSE_UP");
        assertThat(evidence.get("source").asString()).isEqualTo("FARMER");

        mvc.perform(post("/api/reports/" + reportId + "/submit")).andExpect(status().isOk());
        clock.advanceDays(4);
        long followUpId = body(mvc.perform(post("/api/reports/" + reportId + "/observations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"observedAt\": \"2026-12-11T08:30:00+09:00\", \"estimatedDamageAreaM2\": 1800}")))
                .get("id").asLong();

        // AI가 mode=mock, next_action=CREATE_SUPPLEMENT_DRAFT로 답하면 MOCK으로 기록하고 보완 권장 이벤트를 낸다.
        JsonNode analysis = body(mvc.perform(post("/api/observations/" + followUpId + "/analyze")));
        assertThat(analysis.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(analysis.get("source").asString()).isEqualTo("MOCK");
        assertThat(analysis.get("comparedObservationIds").get(0).asLong()).isEqualTo(initialId);
        assertThat(events.stream(SupplementRecommendedEvent.class).count()).isEqualTo(1);

        JsonNode temporalRequest = mapper.readTree(REQUESTS.get("/ai/temporal"));
        assertThat(temporalRequest.get("report").get("report_id").asString()).startsWith("JEJU-2026-");
        assertThat(temporalRequest.get("report").get("reported_at").asString()).startsWith("2026-12-07T09:00");
        assertThat(temporalRequest.get("previous_observations").size()).isEqualTo(1);
        assertThat(temporalRequest.get("previous_observations").get(0).get("observation_id").asString())
                .isEqualTo(String.valueOf(initialId));
        assertThat(temporalRequest.get("current_observation").get("observation_id").asString())
                .isEqualTo(String.valueOf(followUpId));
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
                    case "/ai/review" -> REVIEW_CALLS.incrementAndGet() == 1
                            ? """
                              {"success": false, "report_id": null, "result": null, "next_action": "MANUAL_INPUT",
                               "errors": [{"code": "LLM_TIMEOUT", "message": "분석 시간이 초과되었습니다.", "field": null}],
                               "mode": "live"}"""
                            : """
                              {"success": true, "report_id": "x", "result": {"observed_damage": []},
                               "next_action": "READY_TO_SUBMIT", "errors": [], "mode": "live"}""";
                    case "/ai/temporal" -> {
                        String firstPrevious = request.replaceAll("(?s).*\"previous_observations\":\\[\\{\"observation_id\":\"(\\d+)\".*", "$1");
                        yield """
                              {"success": true, "report_id": "x",
                               "result": {"compared_observation_ids": ["%s"], "supplement_recommended": false},
                               "next_action": "CREATE_SUPPLEMENT_DRAFT", "errors": [], "mode": "mock"}"""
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
}
