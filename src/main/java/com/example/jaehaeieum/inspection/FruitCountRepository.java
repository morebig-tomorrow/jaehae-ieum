package com.example.jaehaeieum.inspection;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface FruitCountRepository extends JpaRepository<FruitCount, Long> {

    List<FruitCount> findByReportIdOrderByIdAsc(Long reportId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FruitCount> findLockedByDedupKey(String dedupKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FruitCount> findLockedById(Long id);

    @Query("""
            select count(c) > 0 from FruitCount c
            where (c.frontEvidenceId in :ids or c.backEvidenceId in :ids or c.groundEvidenceId in :ids)
              and c.reportId <> :reportId
            """)
    boolean usedByOtherReport(Collection<Long> ids, Long reportId);

    @Query("""
            select count(c) > 0 from FruitCount c
            where (c.frontEvidenceId in :ids or c.backEvidenceId in :ids or c.groundEvidenceId in :ids)
              and c.reportId = :reportId and (c.zoneNo <> :zoneNo or c.treeNo <> :treeNo)
            """)
    boolean usedByOtherTree(Collection<Long> ids, Long reportId, int zoneNo, int treeNo);
}
