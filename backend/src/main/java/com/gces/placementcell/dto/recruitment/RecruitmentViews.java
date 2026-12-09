package com.gces.placementcell.dto.recruitment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Read models of the recruitment workspace. */
public final class RecruitmentViews {

    private RecruitmentViews() {
    }

    /** One job on the recruitment board. */
    public record JobCard(
            Long jobId,
            String jobRole,
            Long companyId,
            String companyName,
            String companyLogoUrl,
            String companyLogoColor,
            String status,
            String ctcText,
            LocalDate postedDate,
            LocalDate applicationDeadline,
            boolean deadlinePassed,
            boolean deleted,
            boolean archived,
            LocalDateTime archivedAt,
            String academicYear,
            int roundCount,
            long totalApplicants,
            long inProgress,
            long selected,
            long rejected,
            Map<String, Long> statusCounts,
            LocalDateTime lastActivity) {
    }

    public record Round(
            Long id,
            int roundNumber,
            String roundName,
            String roundMode,
            LocalDate scheduledOn,
            String description,
            long inRound,
            long cleared,
            long notCleared,
            long absent) {
    }

    public record RoundResultView(
            Long roundId,
            String result,
            String remarks,
            LocalDateTime decidedAt) {
    }

    public record Applicant(
            Long applicationId,
            Long studentId,
            String studentName,
            String registerNumber,
            String departmentCode,
            String batch,
            BigDecimal cgpa,
            Integer activeBacklogs,
            String email,
            String phone,
            String placementStatus,
            boolean hasResume,
            String status,
            String currentStage,
            Long currentRoundId,
            LocalDateTime appliedOn,
            LocalDateTime updatedAt,
            List<RoundResultView> roundResults) {
    }

    public record Pipeline(
            JobCard job,
            boolean readOnly,
            List<Round> rounds,
            List<Applicant> applicants) {
    }
}
