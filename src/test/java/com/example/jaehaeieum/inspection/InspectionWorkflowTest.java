package com.example.jaehaeieum.inspection;

import java.time.OffsetDateTime;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.document.DocumentService;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InspectionWorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired ReportService reports;
    @Autowired InspectionService inspections;
    @Autowired InspectionPlanService plans;
    @Autowired DocumentService documents;
    @Autowired DemoClock clock;

    @Test
    void 조사대장_재요청은_같은_버전을_반환하고_미측정_면적을_보존한다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        long disasterId = mapper.readTree(mvc.perform(get("/api/disasters")).andReturn()
                .getResponse().getContentAsByteArray()).get(0).path("id").asLong();
        var response = mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "demo-inspection", "location": "가상리",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300, "initialDamageAreaM2": 1000,
                 "observedAt": "2026-12-07T08:00:00+09:00"}
                """.formatted(disasterId))).andExpect(status().isCreated()).andReturn();
        long id = mapper.readTree(response.getResponse().getContentAsByteArray()).path("report").path("id").asLong();
        String path = "/api/reports/" + id;

        mvc.perform(post(path + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\":\"가상 사례\"}")).andExpect(status().isOk());
        mvc.perform(get(path + "/inspection-plan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.estimatedMinutes").value(75));
        reports.changeStatus(id, ReportStatus.ASSIGNED);
        inspections.start(id);
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(path + "/inspections").header("Idempotency-Key", "inspection")
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"inspectorName":"가상 조사자","checklistResults":[
                               {"itemId":"C-03","label":"피해 면적","value":"UNABLE_TO_CONFIRM"}
                             ],"inspectedDamageAreaM2":null,"evidenceIds":[]}
                            """)).andExpect(status().isCreated());
            mvc.perform(post(path + "/documents").header("Idempotency-Key", "document"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(1));
        }
        mvc.perform(get(path + "/documents")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].content.report.initialDamageAreaM2").value(1000))
                .andExpect(jsonPath("$[0].content.inspection.inspectedDamageAreaM2").isEmpty());
        long originalDocumentId = documents.findAll(id).getFirst().id();
        mvc.perform(patch(path + "/documents/" + originalDocumentId + "/opinion")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"opinions\":[\"현장 측정값을 다시 확인할 예정입니다.\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.content.officerOpinion[0]").value("현장 측정값을 다시 확인할 예정입니다."))
                .andExpect(jsonPath("$.content.inspection.inspectedDamageAreaM2").isEmpty());
        mvc.perform(get(path + "/documents")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].content.officerOpinion").doesNotExist());
        documents.confirm(id, documents.findAll(id).getFirst().id());

        clock.advanceDays(2);
        mvc.perform(post(path + "/observations").contentType(MediaType.APPLICATION_JSON).content("""
                {"observedAt":"2026-12-09T08:00:00+09:00","description":"변색",
                 "estimatedDamageAreaM2":1800,"evidenceIds":[]}
                """)).andExpect(status().isCreated());
        mvc.perform(get(path + "/inspection-plan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.changeRequired").value(true))
                .andExpect(jsonPath("$.reviewRequiredAfterInspection").value(true));
        plans.refresh(id);
        mvc.perform(get(path + "/inspection-plan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.changeRequired").value(false))
                .andExpect(jsonPath("$.reviewRequiredAfterInspection").value(true));
    }
}
