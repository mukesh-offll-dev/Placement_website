package com.gces.placementcell.dto.recruitment;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record RecruitmentActionRequest(
        @NotEmpty(message = "Choose at least one applicant")
        @Size(max = 1000, message = "At most 1000 applicants at a time")
        List<Long> applicationIds,
        @NotNull(message = "Action is required") RecruitmentAction action,
        Long roundId,
        @Size(max = 255, message = "Remarks cannot exceed 255 characters") String remarks,
        LocalDate stageDate,
        Boolean notifyStudents) {

    public boolean shouldNotify() {
        return notifyStudents == null || notifyStudents;
    }
}
