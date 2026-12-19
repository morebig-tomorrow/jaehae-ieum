package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.context.annotation.Import;

import com.example.jaehaeieum.TestcontainersConfiguration;
import com.example.jaehaeieum.disaster.DisasterEventService;
import com.example.jaehaeieum.report.dto.ReportResponse;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "jaehae.demo.seed-reports=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoReportSeederTest {

    @Autowired ReportService reports;
    @Autowired DisasterEventService disasters;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    void 가상_신고_35건을_권역별로_확정하고_0001번은_비워둔다() {
        var seeded = seeded();

        assertThat(seeded).hasSize(35);
        Map<String, Long> byRegion = seeded.stream()
                .collect(Collectors.groupingBy(ReportResponse::region, Collectors.counting()));
        assertThat(byRegion).containsEntry("남원읍", 17L).containsEntry("성산읍", 12L).containsEntry("표선면", 6L);
        assertThat(seeded).extracting(ReportResponse::reportNumber).doesNotContain("JEJU-2026-0001");
        assertThat(seeded).allSatisfy(r -> {
            assertThat(r.initialDamageAreaM2()).isLessThanOrEqualTo(r.cultivationAreaM2());
            assertThat(r.supplementUnavailableReason()).isEqualTo(VirtualReport.REASON);
        });

        // 다시 실행해도 같은 신고를 돌려주고 새로 만들지 않는다.
        Long disasterId = disasters.findAll().getFirst().getId();
        DemoReportSeeder.plan(disasterId).forEach(reports::seedVirtual);
        assertThat(seeded()).hasSize(35);
    }

    /** 웹이 아직 좌표를 보내지 않으므로 시연 농민 신고는 좌표가 없는 경우로 확인한다. */
    @Test
    void 좌표_없는_시연_농민_신고까지_36건이_조사팀_6개에_모두_배치된다() throws Exception {
        assertThat(seeded()).extracting(r -> reports.get(r.id()).getLatitude()).doesNotContainNull();
        Long disasterId = disasters.findAll().getFirst().getId();
        String created = mvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content("""
                {"disasterEventId": %d, "farmerId": "demo-farmer-test", "location": "서귀포시 남원읍 (시연 농민)",
                 "region": "남원읍", "cropType": "노지감귤", "cultivationAreaM2": 3300, "initialDamageAreaM2": 1000,
                 "observedAt": "2026-12-07T08:00:00+09:00"}
                """.formatted(disasterId))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long demoReportId = mapper.readTree(created).path("report").path("id").asLong();
        mvc.perform(post("/api/reports/" + demoReportId + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplementUnavailableReason\":\"가상 사례\"}")).andExpect(status().isOk());

        var allocation = mapper.readTree(mvc.perform(post("/api/allocations").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(allocation.path("unassignedReportIds").size()).isZero();
        assertThat(allocation.path("assignments").size()).isEqualTo(36);
        assertThat(allocation.path("assignments").valueStream()
                .collect(Collectors.groupingBy(visit -> visit.path("teamId").asLong(), Collectors.counting())).values())
                .containsOnly(6L);
        assertThat(allocation.path("assignments").valueStream().map(visit -> visit.path("reportId").asLong()))
                .contains(demoReportId);
        mvc.perform(post("/api/allocations/" + allocation.path("id").asLong() + "/confirm")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    private List<ReportResponse> seeded() {
        return reports.findSummaries(null).stream()
                .filter(r -> r.farmerId().startsWith(DemoReportSeeder.FARMER_PREFIX))
                .toList();
    }
}
