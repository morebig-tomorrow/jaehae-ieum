package com.example.jaehaeieum.allocation;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.jaehaeieum.global.ApiException;
import com.example.jaehaeieum.global.clock.DemoClock;
import com.example.jaehaeieum.observation.ObservationRecordedEvent;
import com.example.jaehaeieum.report.ReportService;
import com.example.jaehaeieum.report.ReportStatus;

@Service
@Transactional(readOnly = true)
class AllocationService {

    private static final int DEFAULT_MINUTES = 60;

    private final TeamRepository teams;
    private final AllocationRepository allocations;
    private final AssignmentRepository assignments;
    private final ReportService reports;
    private final DemoClock clock;
    private final ObjectProvider<AllocationPlanLookup> planLookup;

    AllocationService(TeamRepository teams, AllocationRepository allocations, AssignmentRepository assignments,
            ReportService reports, DemoClock clock, ObjectProvider<AllocationPlanLookup> planLookup) {
        this.teams = teams;
        this.allocations = allocations;
        this.assignments = assignments;
        this.reports = reports;
        this.clock = clock;
        this.planLookup = planLookup;
    }

    List<Team.Summary> teams() {
        return teams.findAllByOrderById().stream().map(Team::summary).toList();
    }

    Allocation.Summary get(Long id) {
        return find(id).summary();
    }

    @Transactional
    public Allocation.Summary propose(Set<Long> urgentReportIds, String key) {
        List<Team.Summary> availableTeams = teams.lockTeams().stream().map(Team::summary).toList();
        if (key != null) {
            var existing = allocations.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                return existing.get().summary();
            }
        }
        var candidates = reports.findSummaries(ReportStatus.SUBMITTED).stream()
                .map(report -> new AllocationRules.Candidate(report.id(), report.region(), minutes(report.id()),
                        report.reportedAt(), urgentReportIds.contains(report.id())))
                .toList();
        LocalDate date = clock.today();
        var result = AllocationRules.plan(candidates, availableTeams, confirmed(date));
        return allocations.save(new Allocation(date, key, result)).summary();
    }

    @Transactional
    public Allocation.Summary confirm(Long id) {
        Map<Long, Team.Summary> availableTeams = teams.lockTeams().stream().map(Team::summary)
                .collect(Collectors.toMap(Team.Summary::id, Function.identity()));
        Allocation allocation = find(id);
        if (allocation.isConfirmed()) {
            return allocation.summary();
        }
        Map<Long, Integer> usedMinutes = new HashMap<>();
        Map<Long, Integer> lastVisit = new HashMap<>();
        for (Assignment assignment : confirmed(allocation.scheduledDate())) {
            var visit = assignment.summary();
            usedMinutes.merge(visit.teamId(), visit.estimatedMinutes(), Integer::sum);
            lastVisit.merge(visit.teamId(), visit.visitOrder(), Math::max);
        }
        if (allocation.assignments().isEmpty()) {
            throw ApiException.conflict("EMPTY_ALLOCATION", "배정할 신고가 없습니다.");
        }
        for (Assignment assignment : allocation.assignments()) {
            var visit = assignment.summary();
            Team.Summary team = availableTeams.get(visit.teamId());
            int total = usedMinutes.merge(visit.teamId(), visit.estimatedMinutes(), Integer::sum);
            if (visit.changeObservationId() != null || team == null
                    || !team.permittedRegions().contains(assignment.region()) || total > team.availableMinutes()
                    || visit.visitOrder() <= lastVisit.getOrDefault(visit.teamId(), 0)
                    || visit.estimatedMinutes() != minutes(visit.reportId())) {
                throw ApiException.conflict("ALLOCATION_REPLAN_REQUIRED", "자료나 팀 배치가 변경되었습니다. 배치안을 다시 생성하세요.");
            }
            reports.changeStatus(visit.reportId(), ReportStatus.ASSIGNED);
        }
        allocation.confirm();
        return allocation.summary();
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markChange(ObservationRecordedEvent event) {
        teams.lockTeams();
        assignments.findByReportId(event.reportId()).forEach(assignment -> assignment.markChange(event));
    }

    private Allocation find(Long id) {
        return allocations.findById(id).orElseThrow(() -> ApiException.notFound("배치안", id));
    }

    private List<Assignment> confirmed(LocalDate date) {
        return assignments.findByDateAndStatus(date, Allocation.Status.CONFIRMED);
    }

    private int minutes(Long reportId) {
        AllocationPlanLookup lookup = planLookup.getIfAvailable();
        return lookup == null ? DEFAULT_MINUTES : lookup.findEstimatedMinutes(reportId)
                .filter(minutes -> minutes > 0).orElse(DEFAULT_MINUTES);
    }
}
