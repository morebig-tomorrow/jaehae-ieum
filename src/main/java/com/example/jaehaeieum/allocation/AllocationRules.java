package com.example.jaehaeieum.allocation;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 가까운 농가끼리 묶는 그리디 배치. 팀이 하루에 쓰는 시간은 조사 시간과 농가 사이 이동 시간의 합이다.
 * 긴급 신고를 먼저 넣고, 팀마다 마지막 방문지에서 가장 가까운 농가를 남은 시간 안에서 이어 붙인다.
 */
final class AllocationRules {

    private AllocationRules() {
    }

    static Result plan(List<Candidate> candidates, List<Team.Summary> teams, List<Stop> confirmed, TravelTime travel) {
        Map<Long, Route> routes = new HashMap<>();
        teams.forEach(team -> routes.put(team.id(), new Route(team)));
        confirmed.stream().sorted(Comparator.comparingInt(Stop::visitOrder)).forEach(stop -> {
            Route route = routes.get(stop.teamId());
            if (route != null) {
                route.add(stop.location(), stop.estimatedMinutes() + stop.travelMinutes(), stop.visitOrder());
            }
        });
        // 갈 수 있는 권역이 적은 팀부터 채워, 여러 권역을 맡는 팀이 남은 농가를 받게 한다.
        List<Route> byRegionCount = routes.values().stream()
                .sorted(Comparator.comparingInt((Route route) -> route.team.permittedRegions().size())
                        .thenComparing(route -> route.team.id()))
                .toList();

        List<Candidate> waiting = new ArrayList<>(candidates.stream()
                .sorted(Comparator.comparing(Candidate::urgent).reversed()
                        .thenComparing(Candidate::reportedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Candidate::reportId))
                .toList());
        List<Visit> visits = new ArrayList<>();

        for (Candidate urgent : waiting.stream().filter(Candidate::urgent).toList()) {
            byRegionCount.stream().filter(route -> route.canVisit(urgent, travel))
                    .min(Comparator.comparingInt(route -> route.travelTo(urgent, travel)))
                    .ifPresent(route -> {
                        visits.add(route.visit(urgent, travel));
                        waiting.remove(urgent);
                    });
        }
        for (Route route : byRegionCount) {
            while (true) {
                // 첫 방문지는 이동 시간이 모두 0이라 가장 오래 기다린 신고가 된다.
                var nearest = waiting.stream().filter(candidate -> route.canVisit(candidate, travel))
                        .min(Comparator.comparingInt(candidate -> route.travelTo(candidate, travel)));
                if (nearest.isEmpty()) {
                    break;
                }
                visits.add(route.visit(nearest.get(), travel));
                waiting.remove(nearest.get());
            }
        }
        return new Result(visits, waiting.stream().map(Candidate::reportId).toList());
    }

    private static class Route {
        private final Team.Summary team;
        private int remaining;
        private int lastVisit;
        private TravelTime.Point lastLocation;

        Route(Team.Summary team) {
            this.team = team;
            this.remaining = team.availableMinutes();
        }

        int travelTo(Candidate candidate, TravelTime travel) {
            return lastVisit == 0 ? 0 : travel.minutes(lastLocation, candidate.location());
        }

        boolean canVisit(Candidate candidate, TravelTime travel) {
            return candidate.region() != null && team.permittedRegions().contains(candidate.region())
                    && candidate.estimatedMinutes() + travelTo(candidate, travel) <= remaining;
        }

        Visit visit(Candidate candidate, TravelTime travel) {
            int travelMinutes = travelTo(candidate, travel);
            add(candidate.location(), candidate.estimatedMinutes() + travelMinutes, lastVisit + 1);
            return new Visit(candidate, team.id(), lastVisit, travelMinutes);
        }

        void add(TravelTime.Point location, int minutes, int visitOrder) {
            remaining -= minutes;
            lastVisit = visitOrder;
            lastLocation = location;
        }
    }

    /** @param location 농가 좌표. 모르면 null */
    record Candidate(Long reportId, String region, int estimatedMinutes, OffsetDateTime reportedAt, boolean urgent,
            TravelTime.Point location) {
    }

    /** 그날 이미 확정된 방문 */
    record Stop(Long teamId, int visitOrder, int estimatedMinutes, int travelMinutes, TravelTime.Point location) {
    }

    /** @param travelMinutes 직전 방문지에서 오는 시간. 그날 첫 방문이면 0 */
    record Visit(Candidate candidate, Long teamId, int visitOrder, int travelMinutes) {
    }

    record Result(List<Visit> visits, List<Long> unassigned) {
    }
}
