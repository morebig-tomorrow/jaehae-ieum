package com.example.jaehaeieum.supplement;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.global.clock.DemoClock;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SupplementFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    DemoClock clock;

    @Test
    void 시점_비교를_바탕으로_보완_초안을_한_번_저장하고_검토한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))).get(0).get("id").asLong();
        String create = """
                {"disasterEventId":%d,"farmerId":"supplement-farmer","location":"남원읍 일대",
                 "region":"남원읍","cropType":"노지감귤","cultivationAreaM2":3300,"initialDamageAreaM2":1000,
                 "observedAt":"2026-12-07T08:00:00+09:00","description":"과피 상처"}
                """.formatted(disasterId);
        long reportId = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON)
                .content(create)).andExpect(status().isCreated())).get("report").get("id").asLong();
        String report = "/api/reports/" + reportId;
        mvc.perform(get("/api/reports")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(not(hasItem((int) reportId))));
        mvc.perform(post(report + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\":\"출입 통제\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/reports")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem((int) reportId)));

        long observationId = body(mvc.perform(post(report + "/observations").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"observedAt":"2026-12-07T08:30:00+09:00","description":"낙과",
                         "estimatedDamageAreaM2":1800}
                        """)).andExpect(status().isCreated())).get("id").asLong();
        String analyze = "/api/observations/" + observationId + "/analyze";
        long analysisId = body(mvc.perform(post(analyze)).andExpect(status().isOk())).get("id").asLong();
        mvc.perform(post(analyze)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(analysisId));

        JsonNode supplements = body(mvc.perform(get(report + "/supplements")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reviewStatus").value("PENDING"))
                .andExpect(jsonPath("$[0].analysisId").value(analysisId))
                .andExpect(jsonPath("$[0].document.aiSource").value("MOCK"))
                .andExpect(jsonPath("$[0].document.initialObservation.estimatedDamageAreaM2").value(1000))
                .andExpect(jsonPath("$[0].document.currentObservation.estimatedDamageAreaM2").value(1800)));
        mvc.perform(patch("/api/supplements/" + supplements.get(0).get("id").asLong())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reviewStatus\":\"ACCEPTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("ACCEPTED"))
                .andExpect(jsonPath("$.reviewedAt").exists());
    }

    private JsonNode body(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
