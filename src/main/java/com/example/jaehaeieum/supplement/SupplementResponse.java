package com.example.jaehaeieum.supplement;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

public record SupplementResponse(Long id, Long reportId, Long observationId, Long analysisId,
        SupplementReviewStatus reviewStatus, JsonNode document, OffsetDateTime createdAt, OffsetDateTime reviewedAt) {
}
