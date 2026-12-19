package com.example.jaehaeieum.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class AllocationRulesTest {

    @Test
    void 긴급과_오래_대기한_사건을_우선하고_권역과_가용_시간을_지킨다() {
        var early = OffsetDateTime.parse("2026-12-07T09:00:00+09:00");
        var teams = List.of(new Team.Summary(1L, "조사팀 1", 60, List.of("남원읍")),
                new Team.Summary(2L, "조사팀 2", 30, List.of("표선면")));
        var candidates = List.of(new AllocationRules.Candidate(1L, "남원읍", 30, early, false),
                new AllocationRules.Candidate(2L, "남원읍", 30, early.plusDays(1), false),
                new AllocationRules.Candidate(3L, "남원읍", 30, early.plusDays(2), true),
                new AllocationRules.Candidate(4L, "성산읍", 30, early.plusDays(1), false),
                new AllocationRules.Candidate(5L, "표선면", 30, early.plusDays(1), false));
        var plan = AllocationRules.plan(candidates, teams, List.of());

        assertThat(plan.visits()).extracting(visit -> visit.candidate().reportId()).containsExactly(3L, 1L, 5L);
        assertThat(plan.visits()).extracting(AllocationRules.Visit::teamId).containsExactly(1L, 1L, 2L);
        assertThat(plan.visits()).extracting(AllocationRules.Visit::visitOrder).containsExactly(1, 2, 1);
        assertThat(plan.unassigned()).containsExactly(2L, 4L);
    }

    @Test
    void 양립하는_가상_36건을_6팀에_6건씩_배치한다() {
        var date = OffsetDateTime.parse("2026-12-07T09:00:00+09:00");
        var candidates = IntStream.rangeClosed(1, 36)
                .mapToObj(i -> new AllocationRules.Candidate((long) i, "남원읍", 60, date, false)).toList();
        var teams = IntStream.rangeClosed(1, 6)
                .mapToObj(i -> new Team.Summary((long) i, "가상 조사팀 " + i, 360, List.of("남원읍"))).toList();
        var plan = AllocationRules.plan(candidates, teams, List.of());

        assertThat(plan.unassigned()).isEmpty();
        assertThat(plan.visits()).hasSize(36);
        for (var team : teams) {
            assertThat(plan.visits().stream().filter(visit -> visit.teamId().equals(team.id())))
                    .hasSize(6);
        }
    }
}
