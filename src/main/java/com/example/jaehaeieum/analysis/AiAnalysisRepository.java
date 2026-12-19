package com.example.jaehaeieum.analysis;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.jaehaeieum.ai.AiAgent;
import com.example.jaehaeieum.ai.AiSource;

public interface AiAnalysisRepository extends JpaRepository<AiAnalysis, Long> {

    Optional<AiAnalysis> findByDedupKey(String dedupKey);

    List<AiAnalysis> findByReportIdAndSourceOrderByCreatedAtAscIdAsc(Long reportId, AiSource source);

    Optional<AiAnalysis> findFirstByReportIdAndAgentTypeAndSourceOrderByIdDesc(
            Long reportId, AiAgent agentType, AiSource source);

    Optional<AiAnalysis> findFirstByReportIdAndAgentTypeAndSourceAndStatusOrderByIdDesc(
            Long reportId, AiAgent agentType, AiSource source, AnalysisStatus status);
}
