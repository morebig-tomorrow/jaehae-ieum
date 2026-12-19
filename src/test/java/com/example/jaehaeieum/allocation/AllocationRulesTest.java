package com.example.jaehaeieum.allocation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class AllocationRulesTest {

    static final OffsetDateTime EARLY = OffsetDateTime.parse("2026-12-07T09:00:00+09:00");
    /** 30km/h면 1km에 2분 */
    static final TravelTime TRAVEL = new TravelTime(30, 15);

    @Test
    void 긴급과_오래_대기한_사건을_우선하고_권역과_가용_시간을_지킨다() {
        var teams = List.of(team(1, 60, "남원읍"), team(2, 30, "표선면"));
        var spot = at(0);
        var candidates = List.of(candidate(1, "남원읍", 30, 0, false, spot), candidate(2, "남원읍", 30, 1, false, spot),
                candidate(3, "남원읍", 30, 2, true, spot), candidate(4, "성산읍", 30, 1, false, spot),
                candidate(5, "표선면", 30, 1, false, spot));
        var plan = AllocationRules.plan(candidates, teams, List.of(), TRAVEL);

        assertThat(route(plan, 1)).containsExactly(3L, 1L);
        assertThat(route(plan, 2)).containsExactly(5L);
        assertThat(plan.unassigned()).containsExactly(2L, 4L);
    }

    @Test
    void 마지막_방문지에서_가까운_농가를_차례로_잇고_이동_시간을_적는다() {
        // 접수 순서와 위치 순서를 다르게 둔다.
        var candidates = List.of(candidate(1, "남원읍", 60, 0, false, at(0)), candidate(2, "남원읍", 60, 1, false, at(9)),
                candidate(3, "남원읍", 60, 2, false, at(2)), candidate(4, "남원읍", 60, 3, false, at(5)));
        var plan = AllocationRules.plan(candidates, List.of(team(1, 480, "남원읍")), List.of(), TRAVEL);

        assertThat(route(plan, 1)).containsExactly(1L, 3L, 4L, 2L);
        assertThat(plan.visits()).extracting(AllocationRules.Visit::visitOrder).containsExactly(1, 2, 3, 4);
        assertThat(plan.visits()).extracting(AllocationRules.Visit::travelMinutes).containsExactly(0, 4, 6, 8);
    }

    @Test
    void 같은_읍면이라도_먼_농가는_가까운_농가_묶음과_나눈다() {
        // 두 마을이 20km 떨어져 있다. 접수는 번갈아 들어왔다.
        var candidates = List.of(candidate(1, "남원읍", 60, 0, false, at(0)), candidate(2, "남원읍", 60, 1, false, at(20)),
                candidate(3, "남원읍", 60, 2, false, at(1)), candidate(4, "남원읍", 60, 3, false, at(21)));
        var plan = AllocationRules.plan(candidates, List.of(team(1, 130, "남원읍"), team(2, 130, "남원읍")), List.of(), TRAVEL);

        assertThat(route(plan, 1)).containsExactly(1L, 3L);
        assertThat(route(plan, 2)).containsExactly(2L, 4L);
        assertThat(plan.unassigned()).isEmpty();
    }

    @Test
    void 이동_시간까지_더해_가용_시간을_넘으면_배정하지_않는다() {
        var candidates = List.of(candidate(1, "남원읍", 60, 0, false, at(0)), candidate(2, "남원읍", 60, 1, false, at(2)));

        assertThat(AllocationRules.plan(candidates, List.of(team(1, 123, "남원읍")), List.of(), TRAVEL).unassigned())
                .containsExactly(2L);
        assertThat(AllocationRules.plan(candidates, List.of(team(1, 124, "남원읍")), List.of(), TRAVEL).unassigned())
                .isEmpty();
    }

    @Test
    void 좌표를_모르면_이동_시간을_가정값으로_계산한다() {
        var candidates = List.of(candidate(1, "남원읍", 60, 0, false, at(0)), candidate(2, "남원읍", 60, 1, false, null),
                candidate(3, "남원읍", 60, 2, false, at(3)));
        var plan = AllocationRules.plan(candidates, List.of(team(1, 480, "남원읍")), List.of(), TRAVEL);

        assertThat(route(plan, 1)).containsExactly(1L, 3L, 2L);
        assertThat(plan.visits()).extracting(AllocationRules.Visit::travelMinutes).containsExactly(0, 6, 15);
    }

    @Test
    void 그날_확정된_마지막_방문지에서_이어_간다() {
        var confirmed = List.of(new AllocationRules.Stop(1L, 2, 60, 10, at(10)), new AllocationRules.Stop(1L, 1, 60, 0, at(0)));
        var candidates = List.of(candidate(1, "남원읍", 60, 0, false, at(0)), candidate(2, "남원읍", 60, 1, false, at(11)));
        var plan = AllocationRules.plan(candidates, List.of(team(1, 130 + 62, "남원읍")), confirmed, TRAVEL);

        assertThat(route(plan, 1)).containsExactly(2L);
        assertThat(plan.visits().getFirst().visitOrder()).isEqualTo(3);
        assertThat(plan.visits().getFirst().travelMinutes()).isEqualTo(2);
        assertThat(plan.unassigned()).containsExactly(1L);
    }

    private static Team.Summary team(long id, int minutes, String... regions) {
        return new Team.Summary(id, "조사팀 " + id, minutes, List.of(regions));
    }

    private static AllocationRules.Candidate candidate(long id, String region, int minutes, int days, boolean urgent,
            TravelTime.Point location) {
        return new AllocationRules.Candidate(id, region, minutes, EARLY.plusDays(days), urgent, location);
    }

    /** 기준점에서 북쪽으로 km만큼 떨어진 곳. 올림 때문에 1분이 늘지 않게 아주 조금 안쪽에 둔다. */
    private static TravelTime.Point at(double km) {
        return new TravelTime.Point(33.2 + Math.toDegrees(km * 0.9999 / 6371), 126.7);
    }

    private static List<Long> route(AllocationRules.Result plan, long teamId) {
        return plan.visits().stream().filter(visit -> visit.teamId() == teamId)
                .map(visit -> visit.candidate().reportId()).toList();
    }
}
