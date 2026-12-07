package com.gces.placementcell.dto.request;

import com.gces.placementcell.entity.enums.ApplicationStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /admin/notifications/send (and /preview). A notification written by an admin or placement
 * officer, sent in-app and optionally by email.
 *
 * @param audience          STUDENTS (filtered by department and batch), JOB_APPLICANTS (one job's applicants)
 *                          or STUDENT (one student, by register number)
 * @param department        STUDENTS: department code or name; blank = every department
 * @param batch             STUDENTS: batch; blank = every batch
 * @param jobId             JOB_APPLICANTS: the job drive
 * @param applicationStatus JOB_APPLICANTS: only applicants in this status; null = everyone except withdrawn
 * @param registerNumber    STUDENT: the student's register number (case does not matter)
 */
public record SendNotificationRequest(
        @NotNull(message = "Choose who receives the notification")
        Audience audience,

        @Size(max = 100) String department,
        @Size(max = 20) String batch,
        Long jobId,
        ApplicationStatus applicationStatus,

        @NotBlank(message = "Title is required")
        @Size(max = 150, message = "Title cannot exceed 150 characters")
        String title,

        @NotBlank(message = "Message is required")
        @Size(max = 2000, message = "Message cannot exceed 2000 characters")
        String message,

        boolean sendEmail,

        @Size(max = 30, message = "Register number cannot exceed 30 characters") String registerNumber
) {
    public enum Audience { STUDENTS, JOB_APPLICANTS, STUDENT }

    /** Without a register number (the department/batch and job-drive audiences). */
    public SendNotificationRequest(Audience audience, String department, String batch, Long jobId,
                                   ApplicationStatus applicationStatus, String title, String message, boolean sendEmail) {
        this(audience, department, batch, jobId, applicationStatus, title, message, sendEmail, null);
    }
}
