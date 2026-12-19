package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.analysis.SupplementRecommendedEvent;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.ObservationRecordedEvent;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 시연 1~6단계(최초 신고, AI 검토, 확정, 날짜 진행, 추가 제출, 비교)를 테스트용 AI 응답로 끝까지 돌린다.
 */
@SpringBootTest(properties = "jaehae.storage.local-dir=build/test-uploads")
@AutoConfigureMockMvc
@RecordApplicationEvents
@Import(TestcontainersConfiguration.class)
class ReportFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    DemoClock clock;

    @Autowired
    ApplicationEvents events;

    @Test
    void 최초_신고부터_추가_관찰_비교까지_원본을_보존한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();

        // 1. 사진 2장 업로드 후 최초 신고 작성. 같은 Idempotency-Key로 다시 보내도 신고는 하나다.
        long photo1 = upload("initial-1.jpg", "2026-12-07T08:10:00+09:00", "CLOSE_UP");
        long photo2 = upload("initial-2.jpg", null, "CLOSE_UP");
        String createBody = """
                {"disasterEventId": %d, "farmerId": "farmer-demo-1", "location": "서귀포시 남원읍 가상리 1",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300, "initialDamageAreaM2": 1000,
                 "observedAt": "2026-12-07T08:00:00+09:00", "description": "우박으로 과피 상처",
                 "symptoms": ["과피 상처"], "evidenceIds": [%d, %d]}""".formatted(disasterId, photo1, photo2);
        JsonNode created = body(mvc.perform(post("/api/reports").header("Idempotency-Key", "report-1")
                .contentType(MediaType.APPLICATION_JSON).content(createBody)).andExpect(status().isCreated()));
        long reportId = created.get("report").get("id").asLong();
        long initialObservationId = created.get("initialObservation").get("id").asLong();
        assertThat(created.get("missingFields").size()).isZero();
        assertThat(created.get("initialObservation").get("symptoms").get(0).asString()).isEqualTo("과피 상처");
        assertThat(created.get("initialObservation").get("evidences").get(0).get("subject").asString()).isEqualTo("CLOSE_UP");
        JsonNode replay = body(mvc.perform(post("/api/reports").header("Idempotency-Key", "report-1")
                .contentType(MediaType.APPLICATION_JSON).content(createBody)));
        assertThat(replay.get("report").get("id").asLong()).isEqualTo(reportId);

        // 피해 면적이 경작 면적을 넘으면 거절한다.
        mvc.perform(patch("/api/reports/" + reportId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"initialDamageAreaM2\": 4000}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_AREA"));

        // 2. AI 검토: 농지 전경 사진이 없어 추가 촬영을 권한다. 고정 응답으로 검증한다.
        JsonNode review = body(mvc.perform(post("/api/reports/" + reportId + "/review")).andExpect(status().isOk()));
        assertThat(review.get("analysis").get("status").asString()).isEqualTo("COMPLETED");
        assertThat(review.get("analysis").get("source").asString()).isEqualTo("LIVE");
        assertThat(review.get("analysis").get("nextAction").asString()).isEqualTo("REQUEST_MORE_EVIDENCE");
        assertThat(review.get("analysis").get("result").get("evidence_quality").size()).isEqualTo(2);
        assertThat(review.get("analysis").get("result").get("missing_evidence").get(0).get("type").asString())
                .isEqualTo("FIELD_OVERVIEW");
        assertThat(review.get("analysis").get("result").has("missing_fields")).isFalse();
        JsonNode reviewAgain = body(mvc.perform(post("/api/reports/" + reportId + "/review")));
        assertThat(reviewAgain.get("analysis").get("id").asLong()).isEqualTo(review.get("analysis").get("id").asLong());

        // 3. 확정: 업무 번호와 3일 차, 5일 차 재관찰 일정이 생긴다. 확정 후 원본 수정은 막힌다.
        mvc.perform(post("/api/reports/" + reportId + "/submit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.report.monitoringStatus").value("MONITORING"))
                .andExpect(jsonPath("$.report.reportNumber", startsWith("JEJU-2026-")));
        mvc.perform(patch("/api/reports/" + reportId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"initialDamageAreaM2\": 1800}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_ALREADY_SUBMITTED"));

        // 4~5. 5일 차(12/11)로 날짜를 진행하고 추가 피해를 기록한다. 중복 요청은 관찰을 하나만 만든다.
        clock.advanceDays(4);
        long photo3 = upload("followup-1.jpg", "2026-12-11T08:30:00+09:00", "CLOSE_UP");
        long photo4 = upload("followup-2.jpg", "2026-12-11T08:31:00+09:00", "FIELD_OVERVIEW");
        long photo5 = upload("followup-3.png", "2026-12-11T08:32:00+09:00", "DAMAGE_ZONE");
        String observationBody = """
                {"observedAt": "2026-12-11T08:30:00+09:00", "description": "변색, 부패 의심, 낙과",
                 "symptoms": ["변색", "부패 의심", "낙과"],
                 "estimatedDamageAreaM2": 1800, "evidenceIds": [%d, %d, %d]}""".formatted(photo3, photo4, photo5);
        JsonNode followUp = body(mvc.perform(post("/api/reports/" + reportId + "/observations")
                .header("Idempotency-Key", "obs-1").contentType(MediaType.APPLICATION_JSON).content(observationBody))
                .andExpect(status().isCreated()));
        long followUpId = followUp.get("id").asLong();
        assertThat(followUp.get("afterDeadline").asBoolean()).isFalse();
        JsonNode followUpReplay = body(mvc.perform(post("/api/reports/" + reportId + "/observations")
                .header("Idempotency-Key", "obs-1").contentType(MediaType.APPLICATION_JSON).content(observationBody)));
        assertThat(followUpReplay.get("id").asLong()).isEqualTo(followUpId);
        assertThat(events.stream(ObservationRecordedEvent.class).count()).isEqualTo(1);

        // 6. 이전 관찰과 비교한다. 비교 대상과 사용한 사진이 남고, 보완 권장 이벤트가 한 번만 나간다.
        JsonNode analysis = body(mvc.perform(post("/api/observations/" + followUpId + "/analyze"))
                .andExpect(status().isOk()));
        assertThat(analysis.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(ids(analysis.get("comparedObservationIds"))).containsExactly(initialObservationId);
        assertThat(analysis.get("nextAction").asString()).isEqualTo("CREATE_SUPPLEMENT_DRAFT");
        assertThat(analysis.get("result").get("comparability").asString()).isEqualTo("SAME");
        assertThat(analysis.get("result").get("area_changes").get(0).get("is_official").asBoolean()).isFalse();
        assertThat(ids(analysis.get("evidenceIds"))).containsExactly(photo1, photo2, photo3, photo4, photo5);
        assertThat(analysis.get("result").get("supplement_recommended").asBoolean()).isTrue();
        JsonNode analysisAgain = body(mvc.perform(post("/api/observations/" + followUpId + "/analyze")));
        assertThat(analysisAgain.get("id").asLong()).isEqualTo(analysis.get("id").asLong());
        assertThat(events.stream(SupplementRecommendedEvent.class).count()).isEqualTo(1);

        // 타임라인: 최초 1,000㎡와 추가 1,800㎡가 따로 남는다.
        JsonNode timeline = body(mvc.perform(get("/api/reports/" + reportId + "/timeline")).andExpect(status().isOk()));
        JsonNode entries = timeline.get("entries");
        assertThat(entries.size()).isEqualTo(2);
        assertThat(entries.get(0).get("observation").get("observationType").asString()).isEqualTo("INITIAL");
        assertThat(entries.get(0).get("observation").get("estimatedDamageAreaM2").decimalValue()).isEqualByComparingTo("1000");
        assertThat(entries.get(1).get("observation").get("estimatedDamageAreaM2").decimalValue()).isEqualByComparingTo("1800");
        assertThat(entries.get(1).get("analyses").size()).isEqualTo(1);
        assertThat(timeline.get("report").get("initialDamageAreaM2").decimalValue()).isEqualByComparingTo("1000");
        assertThat(timeline.get("checkpoints").get(0).get("state").asString()).isEqualTo("DUE");
        assertThat(timeline.get("checkpoints").get(1).get("state").asString()).isEqualTo("RECORDED");
    }

    @Test
    void 사진이_없으면_보완_불가_사유가_있어야_제출된다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T10:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        String createBody = """
                {"disasterEventId": %d, "farmerId": "farmer-demo-2", "location": "서귀포시 남원읍 가상리 2",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 2000, "initialDamageAreaM2": 500,
                 "observedAt": "2026-12-07T09:30:00+09:00"}""".formatted(disasterId);
        long reportId = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(createBody))).get("report").get("id").asLong();

        mvc.perform(post("/api/reports/" + reportId + "/submit"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EVIDENCE_OR_REASON_REQUIRED"));
        mvc.perform(post("/api/reports/" + reportId + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\": \"과수원 출입이 통제되어 촬영할 수 없음\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.report.supplementUnavailableReason").value("과수원 출입이 통제되어 촬영할 수 없음"));
    }

    @Test
    void 사진_초안은_면적을_모르는_채로_제출하고_공무원_목록에_표시한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        long photoId = upload("photo-draft.jpg", null, null);
        String createBody = """
                {"disasterEventId": %d, "farmerId": "photo-draft-farmer",
                 "location": "서귀포시 남원읍 가상 농지", "region": "남원읍", "cropType": "노지감귤",
                 "observedAt": "2026-12-07T09:00:00+09:00", "evidenceIds": [%d]}""".formatted(disasterId, photoId);
        JsonNode created = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(createBody)).andExpect(status().isCreated()));
        long reportId = created.path("report").path("id").asLong();
        assertThat(created.path("report").path("status").asString()).isEqualTo("DRAFT");
        assertThat(created.path("missingFields").size()).isZero();

        var reportUrl = "/api/reports/" + reportId;
        mvc.perform(post(reportUrl + "/review"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.source").value("LIVE"))
                .andExpect(jsonPath("$.analysis.result.observed_damage[0].source").value("AI_PHOTO"));
        assertThat(officialListContains(reportId)).isFalse();

        JsonNode submitted = body(mvc.perform(post(reportUrl + "/submit")).andExpect(status().isOk()));
        assertThat(submitted.path("report").path("status").asString()).isEqualTo("SUBMITTED");
        assertThat(submitted.path("report").path("initialDamageAreaM2").isNull()).isTrue();
        assertThat(submitted.path("report").path("cultivationAreaM2").isNull()).isTrue();
        assertThat(submitted.path("initialObservation").path("description").isNull()).isTrue();
        assertThat(submitted.path("latestReview").path("result").path("observed_damage").size()).isPositive();
        assertThat(officialListContains(reportId)).isTrue();
    }

    private boolean officialListContains(long reportId) throws Exception {
        JsonNode reports = body(mvc.perform(get("/api/reports")).andExpect(status().isOk()));
        for (JsonNode report : reports) {
            if (report.path("id").asLong() == reportId) return true;
        }
        return false;
    }

    @Test
    void 신고_기한_이후_추가_관찰도_저장하고_표시한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-08T10:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        String createBody = """
                {"disasterEventId": %d, "farmerId": "farmer-demo-3", "location": "서귀포시 남원읍 가상리 3",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 1500, "initialDamageAreaM2": 300,
                 "observedAt": "2026-12-08T09:00:00+09:00", "evidenceIds": [%d]}"""
                .formatted(disasterId, upload("late.jpg", null, null));
        long reportId = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(createBody))).get("report").get("id").asLong();
        mvc.perform(post("/api/reports/" + reportId + "/submit")).andExpect(status().isOk());

        clock.setNow(OffsetDateTime.parse("2026-12-18T10:00:00+09:00"));
        mvc.perform(post("/api/reports/" + reportId + "/observations").contentType(MediaType.APPLICATION_JSON)
                .content("{\"observedAt\": \"2026-12-18T09:00:00+09:00\", \"description\": \"추가 낙과\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.afterDeadline").value(true));
    }

    @Test
    void 농민별_신고_목록은_자기_신고만_최신순으로_준다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T10:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        String template = "{\"disasterEventId\": %d, \"farmerId\": \"%s\"}";
        long first = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(template.formatted(disasterId, "farmer-list-a")))).get("report").get("id").asLong();
        long second = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(template.formatted(disasterId, "farmer-list-a")))).get("report").get("id").asLong();
        mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(template.formatted(disasterId, "farmer-list-b")));

        JsonNode mine = body(mvc.perform(get("/api/farmers/farmer-list-a/reports")).andExpect(status().isOk()));
        List<Long> mineIds = new java.util.ArrayList<>();
        mine.forEach(report -> mineIds.add(report.get("id").asLong()));
        assertThat(mineIds).containsExactly(second, first);
        assertThat(mine.get(0).get("status").asString()).isEqualTo("DRAFT");
    }

    @Test
    void JPEG와_PNG가_아닌_사진은_받지_않는다() throws Exception {
        mvc.perform(multipart("/api/evidences")
                .file(new MockMultipartFile("file", "photo.heic", "image/heic", new byte[] {1, 2, 3})))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_IMAGE_TYPE"));
    }

    private long upload(String name, String capturedAt, String subject) throws Exception {
        String type = name.endsWith(".png") ? "image/png" : "image/jpeg";
        var request = multipart("/api/evidences")
                .file(new MockMultipartFile("file", name, type, new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2}));
        if (capturedAt != null) {
            request.param("capturedAt", capturedAt);
        }
        if (subject != null) {
            request.param("subject", subject);
        }
        return body(mvc.perform(request).andExpect(status().isCreated())).get("id").asLong();
    }

    private JsonNode body(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static List<Long> ids(JsonNode array) {
        List<Long> ids = new java.util.ArrayList<>();
        array.forEach(node -> ids.add(node.asLong()));
        return ids;
    }
}
