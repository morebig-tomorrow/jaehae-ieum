package com.example.jaehaeieum.document;

import java.time.OffsetDateTime;
import jakarta.persistence.*;

@Entity
@Table(name = "inspection_register", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"report_id", "version"}),
        @UniqueConstraint(columnNames = {"report_id", "idempotency_key"})
})
public class Document {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false)
    Long inspectionId;

    @Column(name = "report_id", nullable = false)
    Long reportId;

    int version;

    @Column(name = "idempotency_key")
    String idempotencyKey;

    @Column(columnDefinition = "text", nullable = false)
    String content;

    @Column(nullable = false)
    OffsetDateTime createdAt;

    OffsetDateTime confirmedAt;

    protected Document() {
    }
}
