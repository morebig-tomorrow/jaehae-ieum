package com.example.jaehaeieum.inspection;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.*;

@Entity
public class Inspection {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, unique = true)
    Long reportId;

    @Column(nullable = false)
    String inspectorName;

    @Column(nullable = false)
    OffsetDateTime inspectedAt;

    @Column(columnDefinition = "text", nullable = false)
    String checklistResults;

    @Column(precision = 12, scale = 2)
    BigDecimal inspectedDamageAreaM2;

    @Column(columnDefinition = "text")
    String itemResults;

    long throughObservationId;

    @ElementCollection
    @CollectionTable(name = "inspection_evidence",
            uniqueConstraints = @UniqueConstraint(columnNames = "evidence_id"))
    @Column(name = "evidence_id", nullable = false)
    List<Long> evidenceIds = new ArrayList<>();

    @Column(columnDefinition = "text")
    String notes;

    @Column(columnDefinition = "text")
    String damageScopeNote;

    @Column(columnDefinition = "text")
    String relevanceNote;

    String idempotencyKey;

    protected Inspection() {
    }
}
