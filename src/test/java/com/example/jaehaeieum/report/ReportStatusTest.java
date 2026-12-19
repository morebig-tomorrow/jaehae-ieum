package com.example.jaehaeieum.report;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReportStatusTest {

    @Test
    void 정해진_순서로만_움직인다() {
        assertThat(ReportStatus.DRAFT.canMoveTo(ReportStatus.SUBMITTED)).isTrue();
        assertThat(ReportStatus.SUBMITTED.canMoveTo(ReportStatus.ASSIGNED)).isTrue();
        assertThat(ReportStatus.SUBMITTED.canMoveTo(ReportStatus.CONFIRMED)).isFalse();
        assertThat(ReportStatus.CONFIRMED.canMoveTo(ReportStatus.DRAFT)).isFalse();
    }
}
