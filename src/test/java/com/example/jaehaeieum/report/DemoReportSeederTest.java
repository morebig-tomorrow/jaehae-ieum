package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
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

@SpringBootTest(properties = "jaehae.demo.seed-reports=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoReportSeederTest {

    @Autowired ReportService reports;
    @Autowired DisasterEventService disasters;
    @Autowired MockMvc mvc;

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

    @Test
    void 시연_농민_신고까지_36건이_조사팀_6개에_모두_배치된다() throws Exception {
        Long disasterId = disasters.findAll().getFirst().getId();
        reports.seedVirtual(new VirtualReport("seed-test-demo-farmer", disasterId, "demo-farmer-test",
                "서귀포시 남원읍 (시연 농민)", "남원읍", "노지감귤", BigDecimal.valueOf(3300), BigDecimal.valueOf(1000),
                OffsetDateTime.parse("2026-12-07T09:00:00+09:00"), "시연 농민 신고", List.of("과피 상처")));

        mvc.perform(post("/api/allocations").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.assignments.length()").value(36))
                .andExpect(jsonPath("$.unassignedReportIds.length()").value(0));
    }

    private java.util.List<ReportResponse> seeded() {
        return reports.findSummaries(ReportStatus.SUBMITTED).stream()
                .filter(r -> r.farmerId().startsWith(DemoReportSeeder.FARMER_PREFIX))
                .toList();
    }
}
