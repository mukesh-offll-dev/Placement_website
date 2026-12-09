package com.gces.placementcell.dto.recruitment;

import com.gces.placementcell.entity.PlacementRecord;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PlacementRecordResponse(
        Long id,
        Long studentId,
        String registerNumber,
        String studentName,
        String departmentCode,
        String departmentName,
        String batch,
        String degree,
        Long companyId,
        String companyName,
        Long jobId,
        Long applicationId,
        String jobRole,
        String employmentType,
        BigDecimal ctcValue,
        String ctcText,
        LocalDate placementDate,
        String academicYear,
        String recruitmentOutcome,
        String source,
        String status,
        String remarks,
        String revokeReason,
        LocalDateTime revokedAt,
        String createdBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static PlacementRecordResponse from(PlacementRecord r) {
        return new PlacementRecordResponse(
                r.getId(),
                r.getStudent() == null ? null : r.getStudent().getId(),
                r.getRegisterNumber(), r.getStudentName(), r.getDepartmentCode(), r.getDepartmentName(),
                r.getBatch(), r.getDegree(),
                r.getCompany() == null ? null : r.getCompany().getId(),
                r.getCompanyName(),
                r.getJob() == null ? null : r.getJob().getId(),
                r.getApplication() == null ? null : r.getApplication().getId(),
                r.getJobRole(),
                r.getEmploymentType() == null ? null : r.getEmploymentType().name(),
                r.getCtcValue(), r.getCtcText(), r.getPlacementDate(), r.getAcademicYear(),
                r.getRecruitmentOutcome(),
                r.getSource() == null ? null : r.getSource().name(),
                r.getStatus() == null ? null : r.getStatus().name(),
                r.getRemarks(), r.getRevokeReason(), r.getRevokedAt(),
                r.getCreatedBy() == null ? null : r.getCreatedBy().getEmail(),
                r.getCreatedAt(), r.getUpdatedAt());
    }
}
