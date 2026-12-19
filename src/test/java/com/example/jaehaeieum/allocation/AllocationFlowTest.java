package com.example.jaehaeieum.allocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.inspection.InspectionPlanService;
import com.example.jaehaeieum.report.ReportService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AllocationFlowTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReportService reports;
    @Autowired InspectionPlanService plans;

    @Test
    void 새_관찰로_배치안이_오래되면_다시_생성해야_하고_확정_후에는_배정을_유지한다() throws Exception {
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        String report = """
                {"disasterEventId": %d, "farmerId": "allocation-farmer", "location": "서귀포시 남원읍 가상 농지",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300, "initialDamageAreaM2": 1000,
                 "observedAt": "2026-12-07T08:00:00+09:00", "description": "과피 상처"}
                """.formatted(disasterId);
        long reportId = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(report)).andExpect(status().isCreated())).get("report").get("id").asLong();
        mvc.perform(post("/api/reports/{id}/submit", reportId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\": \"촬영 장비 없음\"}")).andExpect(status().isOk());

        long stale = body(mvc.perform(post("/api/allocations").header("Idempotency-Key", "first")
                ).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PROPOSED")))
                .get("id").asLong();
        mvc.perform(post("/api/allocations").header("Idempotency-Key", "first"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(stale));

        observe(reportId, "추가 관찰");
        mvc.perform(post("/api/allocations/{id}/confirm", stale)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALLOCATION_REPLAN_REQUIRED"));

        long fresh = body(mvc.perform(post("/api/allocations")).andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(post("/api/allocations/{id}/confirm", fresh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(post("/api/allocations/{id}/confirm", fresh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(get("/api/reports/{id}", reportId)).andExpect(jsonPath("$.report.status").value("ASSIGNED"));

        observe(reportId, "확정 후 추가 관찰");
        mvc.perform(get("/api/allocations/{id}", fresh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.assignments[0].changeObservationId").isNumber());
    }

    @Test
    void 농가_좌표로_이동_시간을_더하고_승인할_때_다시_확인한다() throws Exception {
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        // 표선면 시연 팀: 조사 60 + 이동 3 + 조사 90
        long near = submitted(disasterId, "\"latitude\": 33.30, \"longitude\": 126.80, \"cultivationAreaM2\": 2999");
        long large = submitted(disasterId, "\"latitude\": 33.31, \"longitude\": 126.81, \"cultivationAreaM2\": 10000");

        JsonNode allocation = body(mvc.perform(post("/api/allocations")).andExpect(status().isCreated()));
        var visits = allocation.path("assignments").valueStream()
                .filter(visit -> List.of(near, large).contains(visit.path("reportId").asLong())).toList();
        assertThat(visits).extracting(visit -> visit.path("reportId").asLong()).containsExactly(near, large);
        assertThat(visits).extracting(visit -> visit.path("visitOrder").asInt()).containsExactly(1, 2);
        assertThat(visits).extracting(visit -> visit.path("estimatedMinutes").asInt()).containsExactly(60, 90);
        assertThat(visits).extracting(visit -> visit.path("travelMinutes").asInt()).containsExactly(0, 3);

        // 조사 시간만 더하면 들어가지만 이동 시간까지 더하면 넘는 경우 승인하지 않는다.
        long teamId = visits.getFirst().path("teamId").asLong();
        String confirm = "/api/allocations/" + allocation.path("id").asLong() + "/confirm";
        jdbc.update("update inspection_teams set available_minutes = 150 where id = ?", teamId);
        try {
            mvc.perform(post(confirm)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ALLOCATION_REPLAN_REQUIRED"));
        } finally {
            jdbc.update("update inspection_teams set available_minutes = 480 where id = ?", teamId);
        }
        mvc.perform(get("/api/reports/{id}", near)).andExpect(jsonPath("$.report.status").value("SUBMITTED"));

        plans.adjustEstimatedMinutes(large, 40);
        mvc.perform(post(confirm)).andExpect(status().isConflict());
        JsonNode adjusted = body(mvc.perform(post("/api/allocations")).andExpect(status().isCreated()));
        assertThat(adjusted.path("assignments").valueStream().filter(visit -> visit.path("reportId").asLong() == large)
                .findFirst().orElseThrow().path("estimatedMinutes").asInt()).isEqualTo(40);
        mvc.perform(post("/api/allocations/{id}/confirm", adjusted.path("id").asLong())).andExpect(status().isOk());
    }

    @Test
    void 좌표는_함께_보내야_하고_주소가_바뀌면_이전_좌표를_쓰지_않는다() throws Exception {
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        String draft = "{\"disasterEventId\": %d, \"farmerId\": \"location-farmer\", \"location\": \"가상리 1\", %s}";
        for (String invalid : List.of("\"latitude\": 33.3", "\"latitude\": 126.8, \"longitude\": 33.3")) {
            mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                    .content(draft.formatted(disasterId, invalid))).andExpect(status().isBadRequest());
        }
        JsonNode created = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(draft.formatted(disasterId, "\"latitude\": 33.3, \"longitude\": 126.8")))
                .andExpect(status().isCreated())).path("report");
        assertThat(created.has("latitude")).isFalse();
        long id = created.path("id").asLong();

        edit(id, "{\"location\": \"가상리 1\", \"cropType\": \"노지감귤\"}");
        assertThat(reports.get(id).getLatitude()).isEqualTo(33.3);
        edit(id, "{\"location\": \"가상리 2\"}");
        assertThat(reports.get(id).getLatitude()).isNull();
        assertThat(reports.get(id).getLongitude()).isNull();
        edit(id, "{\"location\": \"가상리 3\", \"latitude\": 33.4, \"longitude\": 126.9}");
        assertThat(reports.get(id).getLongitude()).isEqualTo(126.9);
    }

    private void edit(long reportId, String content) throws Exception {
        mvc.perform(patch("/api/reports/{id}", reportId).contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isOk());
    }

    private long submitted(long disasterId, String fields) throws Exception {
        long id = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "location-farmer", "location": "서귀포시 표선면 가상 농지",
                 "region": "표선면", "cropType": "노지감귤", "observedAt": "2026-12-07T08:00:00+09:00", %s}
                """.formatted(disasterId, fields))).andExpect(status().isCreated())).path("report").path("id").asLong();
        mvc.perform(post("/api/reports/{id}/submit", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\": \"촬영 장비 없음\"}")).andExpect(status().isOk());
        return id;
    }

    private void observe(long reportId, String description) throws Exception {
        mvc.perform(post("/api/reports/{id}/observations", reportId).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"observedAt":"2026-12-07T08:30:00+09:00","description":"%s","estimatedDamageAreaM2":1800}
                        """.formatted(description))).andExpect(status().isCreated());
    }

    private JsonNode body(ResultActions action) throws Exception {
        return mapper.readTree(action.andReturn().getResponse().getContentAsByteArray());
    }
}
