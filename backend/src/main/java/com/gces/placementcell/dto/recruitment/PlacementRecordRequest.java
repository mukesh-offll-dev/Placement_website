package com.gces.placementcell.dto.recruitment;

import com.gces.placementcell.entity.enums.EmploymentType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Manual placement record (off-campus offer, older year) or an edit of an existing one. */
public record PlacementRecordRequest(
        Long studentId,
        @Size(max = 30) String registerNumber,
        Long companyId,
        @Size(max = 150) String companyName,
        @Size(max = 150) String jobRole,
        EmploymentType employmentType,
        @DecimalMin("0") BigDecimal ctcValue,
        @Size(max = 30) String ctcText,
        LocalDate placementDate,
        @Size(max = 9) String academicYear,
        @Size(max = 500) String recruitmentOutcome,
        @Size(max = 500) String remarks) {
}
