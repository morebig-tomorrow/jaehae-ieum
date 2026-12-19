package com.example.jaehaeieum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.jaehaeieum.global.clock.DemoClock;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdministrativeWorkflowTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired DemoClock clock;

    @Test
    void 추가_피해를_보완하고_배치_승인부터_조사대장_확인까지_처리한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = body(mvc.perform(get("/api/disasters"))
                .andExpect(status().isOk())).get(0).path("id").asLong();
        long reportId = body(mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "workflow-demo", "location": "서귀포시 남원읍",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300,
                 "initialDamageAreaM2": 1000, "damageItems":[
                    {"itemNo":1,"facilityName":"노지감귤","totalAreaM2":3300,"reportedQuantity":{"value":1000,"unit":"㎡"}},
                    {"itemNo":2,"facilityName":"감귤나무","totalAreaM2":20,"reportedQuantity":{"value":40,"unit":"주"}}],
                 "observedAt": "2026-12-07T08:00:00+09:00",
                 "description": "과피 상처"}
                """.formatted(disasterId))).andExpect(status().isCreated())).path("report").path("id").asLong();
        String report = "/api/reports/" + reportId;
        mvc.perform(post(report + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\":\"촬영 불가\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(report + "/inspection-plan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("LIVE"))
                .andExpect(jsonPath("$.plan.checklist[2].item_id").value("C-03-01"))
                .andExpect(jsonPath("$.plan.checklist[3].damage_item_no").value(2))
                .andExpect(jsonPath("$.plan.checklist[3].input_type").value("MEASUREMENT"));
        mvc.perform(post(report + "/inspections/start")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
        mvc.perform(get("/api/reports").param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value((int) reportId));

        clock.advanceDays(4);
        long observationId = body(mvc.perform(post(report + "/observations")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"observedAt":"2026-12-11T08:00:00+09:00", "description":"낙과",
                         "symptoms":["낙과"],"itemEstimates":[
                             {"itemNo":1,"reportedQuantity":{"value":1800,"unit":"㎡"}},
                             {"itemNo":2,"reportedQuantity":{"value":50,"unit":"주"}}]}
                        """)).andExpect(status().isCreated())).path("id").asLong();
        String analyze = "/api/observations/" + observationId + "/analyze";
        mvc.perform(post(analyze)).andExpect(status().isOk());
        mvc.perform(post(analyze)).andExpect(status().isOk());
        JsonNode supplements = body(mvc.perform(get(report + "/supplements")).andExpect(status().isOk()));
        assertThat(supplements.size()).isEqualTo(1);
        assertThat(supplements.get(0).path("reviewStatus").asString()).isEqualTo("PENDING");
        mvc.perform(patch("/api/supplements/" + supplements.get(0).path("id").asLong())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reviewStatus\":\"ACCEPTED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reviewStatus").value("ACCEPTED"));
        mvc.perform(get(report + "/inspection-plan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.changeRequired").value(true));
        mvc.perform(get(report + "/timeline")).andExpect(status().isOk())
                .andExpect(jsonPath("$.report.damageItems[0].reportedQuantity.value").value(1000))
                .andExpect(jsonPath("$.entries[1].observation.itemEstimates[0].reportedQuantity.value").value(1800));

        JsonNode allocation = body(mvc.perform(post("/api/allocations")
                .header("Idempotency-Key", "workflow-demo-allocation")));
        assertThat(allocation.path("assignments").size()).isEqualTo(1);
        assertThat(allocation.path("assignments").get(0).path("reportId").asLong()).isEqualTo(reportId);
        mvc.perform(get(report)).andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("SUBMITTED"));
        String confirm = "/api/allocations/" + allocation.path("id").asLong() + "/confirm";
        mvc.perform(post(confirm)).andExpect(status().isOk());
        mvc.perform(post(confirm)).andExpect(status().isOk());
        mvc.perform(get(report)).andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("ASSIGNED"));

        mvc.perform(post(report + "/inspections/start")).andExpect(status().isNoContent());
        mvc.perform(post(report + "/inspections/start")).andExpect(status().isNoContent());
        mvc.perform(get(report)).andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("IN_PROGRESS"));
        clock.advanceDays(2);
        long photoId = body(mvc.perform(multipart("/api/evidences")
                .file(new MockMultipartFile("file", "workflow.jpg", "image/jpeg",
                        new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2}))
                .param("source", "INSPECTOR").param("subject", "FIELD_OVERVIEW"))
                .andExpect(status().isCreated())).path("id").asLong();
        mvc.perform(post(report + "/inspections").contentType(MediaType.APPLICATION_JSON).content("""
                {"inspectorName":"시연 조사자","checklistResults":[],"evidenceIds":[],
                 "itemResults":[{"damageItemNo":3,"inspectedQuantity":{"value":1,"unit":"주"}}]}
                """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DAMAGE_ITEM"));
        mvc.perform(post(report + "/inspections").header("Idempotency-Key", "workflow-inspection")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"inspectorName":"시연 조사자",
                         "checklistResults":[{"itemId":"C-03-02","label":"실제 피해물량 측정","damageItemNo":2,
                                              "value":"CONFIRMED","measuredValue":45,"measuredUnit":"주","evidenceIds":[%d]}],
                         "itemResults":[{"damageItemNo":1,"inspectedQuantity":{"value":1650,"unit":"㎡"}},
                                        {"damageItemNo":2,"inspectedQuantity":{"value":45,"unit":"주"},"evidenceIds":[%d]}],
                         "evidenceIds":[%d]}
                        """.formatted(photoId, photoId, photoId))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.itemResults[1].inspectedQuantity.unit").value("주"));

        String register = report + "/documents";
        JsonNode draft = body(mvc.perform(post(register).header("Idempotency-Key", "workflow-register")));
        long documentId = draft.path("id").asLong();
        assertThat(draft.path("content").path("report").path("damageItems").get(0).path("reportedQuantity").path("value").decimalValue())
                .isEqualByComparingTo("1000");
        assertThat(draft.path("content").path("inspection").path("itemResults").get(0).path("inspectedQuantity").path("value").decimalValue())
                .isEqualByComparingTo("1650");
        assertThat(draft.path("content").path("farmerEstimates").get(1).path("itemEstimates").get(1)
                .path("reportedQuantity").path("value").asInt()).isEqualTo(50);
        assertThat(draft.path("content").path("evidenceIds").get(0).asLong()).isEqualTo(photoId);
        JsonNode replay = body(mvc.perform(post(register).header("Idempotency-Key", "workflow-register")));
        assertThat(replay.path("id").asLong()).isEqualTo(documentId);
        mvc.perform(get(register)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].version").value(1));

        JsonNode latest = body(mvc.perform(post(register).header("Idempotency-Key", "workflow-register-v2"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(2)));
        mvc.perform(post(register + "/" + documentId + "/confirm"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_NOT_LATEST"));

        String confirmation = register + "/" + latest.path("id").asLong() + "/confirm";
        JsonNode confirmed = body(mvc.perform(post(confirmation)).andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedAt").isNotEmpty()));
        assertThat(confirmed.path("content")).isEqualTo(latest.path("content"));
        assertThat(body(mvc.perform(post(confirmation)).andExpect(status().isOk()))).isEqualTo(confirmed);
        mvc.perform(get(register)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].confirmedAt").value(confirmed.path("confirmedAt").asString()));
        mvc.perform(get(report)).andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("CONFIRMED"));
    }

    private JsonNode body(ResultActions action) throws Exception {
        return mapper.readTree(action.andReturn().getResponse().getContentAsByteArray());
    }
}
