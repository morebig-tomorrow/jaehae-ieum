package com.example.jaehaeieum.allocation;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class AllocationRules {

    private AllocationRules() {
    }

    static Result plan(List<Candidate> candidates, List<Team.Summary> teams, List<Assignment> confirmed) {
        Map<Long, Schedule> schedules = new HashMap<>();
        teams.forEach(team -> schedules.put(team.id(), new Schedule(team.availableMinutes())));
        for (Assignment assignment : confirmed) {
            Assignment.Summary visit = assignment.summary();
            Schedule schedule = schedules.get(visit.teamId());
            if (schedule != null) {
                schedule.add(assignment.region(), visit.estimatedMinutes(), visit.visitOrder());
            }
        }

        List<Visit> visits = new ArrayList<>();
        List<Long> unassigned = new ArrayList<>();
        Comparator<Candidate> priority = Comparator.comparing(Candidate::urgent).reversed()
                .thenComparing(Candidate::reportedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Candidate::reportId);
        for (Candidate candidate : candidates.stream().sorted(priority).toList()) {
            Comparator<Team.Summary> preference = Comparator
                    .comparingInt((Team.Summary team) -> schedules.get(team.id()).visitsIn(candidate.region())).reversed()
                    .thenComparingInt(team -> team.permittedRegions().size())
                    .thenComparingInt(team -> schedules.get(team.id()).remaining)
                    .thenComparing(Team.Summary::id);
            var team = teams.stream()
                    .filter(t -> candidate.region() != null && t.permittedRegions().contains(candidate.region()))
                    .filter(t -> schedules.get(t.id()).remaining >= candidate.estimatedMinutes())
                    .min(preference);
            if (team.isEmpty()) {
                unassigned.add(candidate.reportId());
                continue;
            }
            Long teamId = team.get().id();
            Schedule schedule = schedules.get(teamId);
            int order = schedule.lastVisit + 1;
            schedule.add(candidate.region(), candidate.estimatedMinutes(), order);
            visits.add(new Visit(candidate, teamId, order));
        }
        return new Result(visits, unassigned);
    }

    private static class Schedule {
        private int remaining;
        private int lastVisit;
        private final Map<String, Integer> regionCounts = new HashMap<>();

        Schedule(int remaining) {
            this.remaining = remaining;
        }

        int visitsIn(String region) {
            return regionCounts.getOrDefault(region, 0);
        }

        void add(String region, int minutes, int visitOrder) {
            remaining -= minutes;
            lastVisit = Math.max(lastVisit, visitOrder);
            regionCounts.merge(region, 1, Integer::sum);
        }
    }

    record Candidate(Long reportId, String region, int estimatedMinutes, OffsetDateTime reportedAt, boolean urgent) {
    }

    record Visit(Candidate candidate, Long teamId, int visitOrder) {
    }

    record Result(List<Visit> visits, List<Long> unassigned) {
    }
}
