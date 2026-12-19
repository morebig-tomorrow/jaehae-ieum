package com.example.jaehaeieum.allocation;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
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
@EnableConfigurationProperties(TravelTime.class)
@Transactional(readOnly = true)
class AllocationService {

    private final TeamRepository teams;
    private final AllocationRepository allocations;
    private final AssignmentRepository assignments;
    private final ReportService reports;
    private final DemoClock clock;
    private final AllocationPlanLookup planLookup;
    private final TravelTime travel;

    AllocationService(TeamRepository teams, AllocationRepository allocations, AssignmentRepository assignments,
            ReportService reports, DemoClock clock, AllocationPlanLookup planLookup, TravelTime travel) {
        this.teams = teams;
        this.allocations = allocations;
        this.assignments = assignments;
        this.reports = reports;
        this.clock = clock;
        this.planLookup = planLookup;
        this.travel = travel;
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
                .map(report -> new AllocationRules.Candidate(report.id(), report.region(), planLookup.estimatedMinutes(report.id()),
                        report.reportedAt(), urgentReportIds.contains(report.id()), location(report.id())))
                .toList();
        LocalDate date = clock.today();
        var result = AllocationRules.plan(candidates, availableTeams, confirmedStops(date), travel);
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
        Map<Long, AllocationRules.Stop> lastStop = new HashMap<>();
        for (AllocationRules.Stop stop : confirmedStops(allocation.scheduledDate())) {
            usedMinutes.merge(stop.teamId(), stop.estimatedMinutes() + stop.travelMinutes(), Integer::sum);
            lastStop.merge(stop.teamId(), stop, (a, b) -> a.visitOrder() > b.visitOrder() ? a : b);
        }
        if (allocation.assignments().isEmpty()) {
            throw ApiException.conflict("EMPTY_ALLOCATION", "배정할 신고가 없습니다.");
        }
        for (Assignment assignment : allocation.assignments()) {
            var visit = assignment.summary();
            Team.Summary team = availableTeams.get(visit.teamId());
            AllocationRules.Stop stop = stop(visit);
            AllocationRules.Stop previous = lastStop.put(visit.teamId(), stop);
            int travelMinutes = previous == null ? 0 : travel.minutes(previous.location(), stop.location());
            int total = usedMinutes.merge(visit.teamId(), visit.estimatedMinutes() + travelMinutes, Integer::sum);
            if (visit.changeObservationId() != null || team == null
                    || !team.permittedRegions().contains(assignment.region()) || total > team.availableMinutes()
                    || previous != null && visit.visitOrder() <= previous.visitOrder()
                    || visit.travelMinutes() != travelMinutes
                    || visit.estimatedMinutes() != planLookup.estimatedMinutes(visit.reportId())) {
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

    private List<AllocationRules.Stop> confirmedStops(LocalDate date) {
        return assignments.findByDateAndStatus(date, Allocation.Status.CONFIRMED).stream()
                .map(assignment -> stop(assignment.summary())).toList();
    }

    private AllocationRules.Stop stop(Assignment.Summary visit) {
        return new AllocationRules.Stop(visit.teamId(), visit.visitOrder(), visit.estimatedMinutes(),
                visit.travelMinutes(), location(visit.reportId()));
    }

    private TravelTime.Point location(Long reportId) {
        var report = reports.get(reportId);
        return TravelTime.Point.of(report.getLatitude(), report.getLongitude());
    }
}
