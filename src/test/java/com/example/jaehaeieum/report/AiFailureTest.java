package com.example.jaehaeieum.report;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.global.clock.DemoClock;

/**
 * AI Service에 닿지 못해도 신고는 저장·제출되고, 분석은 FAILED로 남는다.
 */
@SpringBootTest(properties = {
        "jaehae.storage.local-dir=build/test-uploads",
        "test.ai.fixture=false",
        "jaehae.ai.base-url=http://127.0.0.1:9",
        "jaehae.ai.timeout=2s"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AiFailureTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    DemoClock clock;

    @Test
    void AI가_실패해도_신고는_제출된다() throws Exception {
        clock.setNow(OffsetDateTime.parse("2026-12-07T09:00:00+09:00"));
        String disasters = mvc.perform(get("/api/disasters")).andReturn().getResponse().getContentAsString();
        long disasterId = Long.parseLong(disasters.replaceAll("(?s).*?\"id\":(\\d+).*", "$1"));
        String createBody = """
                {"disasterEventId": %d, "farmerId": "farmer-demo-9", "location": "서귀포시 남원읍 가상리 9",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300, "initialDamageAreaM2": 1000,
                 "observedAt": "2026-12-07T08:00:00+09:00"}""".formatted(disasterId);
        String created = mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long reportId = Long.parseLong(created.replaceAll("(?s).*?\"report\":\\{\"id\":(\\d+).*", "$1"));

        mvc.perform(post("/api/reports/" + reportId + "/review"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.status").value("FAILED"))
                .andExpect(jsonPath("$.analysis.source").value("LIVE"));
        mvc.perform(post("/api/reports/" + reportId + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\": \"시연용: 사진 없음\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.status").value("SUBMITTED"));
    }
}
