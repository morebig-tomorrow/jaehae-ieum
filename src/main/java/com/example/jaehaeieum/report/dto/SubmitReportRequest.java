package com.example.jaehaeieum.report.dto;

import jakarta.validation.constraints.Size;

/** @param supplementUnavailableReason 추가 촬영이 불가능할 때의 사유. 사진이 한 장도 없으면 필수다. */
public record SubmitReportRequest(@Size(max = 1000) String supplementUnavailableReason) {
}
