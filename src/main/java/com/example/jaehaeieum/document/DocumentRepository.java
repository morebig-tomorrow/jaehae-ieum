package com.example.jaehaeieum.document;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface DocumentRepository extends JpaRepository<Document, Long> {
    List<Document> findAllByReportIdOrderByVersionDesc(Long reportId);
    Optional<Document> findFirstByReportIdOrderByVersionDesc(Long reportId);
    Optional<Document> findByReportIdAndIdempotencyKey(Long reportId, String idempotencyKey);
}
