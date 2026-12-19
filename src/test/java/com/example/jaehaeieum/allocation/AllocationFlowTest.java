package com.example.jaehaeieum.allocation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.jaehaeieum.TestcontainersConfiguration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AllocationFlowTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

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
