package com.example.jaehaeieum.allocation;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "allocations")
class Allocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDate scheduledDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PROPOSED;

    @Column(unique = true)
    private String idempotencyKey;

    @ElementCollection
    @OrderColumn
    private List<Long> unassignedReportIds = new ArrayList<>();

    @OneToMany(mappedBy = "allocation", cascade = CascadeType.PERSIST)
    @OrderBy("teamId asc, visitOrder asc")
    private List<Assignment> assignments = new ArrayList<>();

    protected Allocation() {
    }

    Allocation(LocalDate date, String key, AllocationRules.Result result) {
        scheduledDate = date;
        idempotencyKey = key;
        unassignedReportIds.addAll(result.unassigned());
        result.visits().forEach(visit -> assignments.add(new Assignment(this, visit)));
    }

    LocalDate scheduledDate() {
        return scheduledDate;
    }

    List<Assignment> assignments() {
        return assignments;
    }

    boolean isConfirmed() {
        return status == Status.CONFIRMED;
    }

    void confirm() {
        status = Status.CONFIRMED;
    }

    Summary summary() {
        return new Summary(id, status, scheduledDate, assignments.stream().map(Assignment::summary)
                .sorted(java.util.Comparator.comparing(Assignment.Summary::teamId)
                        .thenComparingInt(Assignment.Summary::visitOrder)).toList(), List.copyOf(unassignedReportIds));
    }

    enum Status { PROPOSED, CONFIRMED }

    record Summary(Long id, Status status, LocalDate scheduledDate, List<Assignment.Summary> assignments,
            List<Long> unassignedReportIds) {
    }
}
