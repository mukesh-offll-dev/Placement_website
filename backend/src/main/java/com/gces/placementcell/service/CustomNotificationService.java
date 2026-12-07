package com.gces.placementcell.service;

import com.gces.placementcell.dto.request.SendNotificationRequest;
import com.gces.placementcell.dto.request.SendNotificationRequest.Audience;
import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.JobApplication;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import com.gces.placementcell.entity.enums.NotificationPriority;
import com.gces.placementcell.entity.enums.NotificationType;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.JobApplicationRepository;
import com.gces.placementcell.repository.JobRepository;
import com.gces.placementcell.repository.StudentProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A notification an admin or placement officer writes and sends: to students (optionally one
 * department and/or batch) or to the applicants of one job drive (optionally one status). Every
 * recipient gets it in-app; with sendEmail they also get it by email. Delivery runs after the
 * request commits and off the request thread (see {@link NotificationDispatcher}), so a large send
 * or a slow mail server never holds up the screen.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomNotificationService {

    /** How many recipient names the preview lists. */
    private static final int PREVIEW_NAMES = 10;

    private final StudentProfileRepository studentProfileRepository;
    private final JobApplicationRepository applicationRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditService auditService;

    /** Who a send right now would reach. Nothing is sent. */
    public record Preview(int count, int emailable, List<String> names) {}

    /** What was sent. */
    public record Result(int recipients, boolean emailed) {}

    @Transactional(readOnly = true)
    public Preview preview(SendNotificationRequest request) {
        List<StudentProfile> students = recipients(request);
        return new Preview(students.size(),
                (int) students.stream().filter(s -> !StudentIdentity.isUndeliverableEmail(s.getUser().getEmail())).count(),
                students.stream().limit(PREVIEW_NAMES).map(CustomNotificationService::label).toList());
    }

    @Transactional
    public Result send(String senderEmail, SendNotificationRequest request) {
        User sender = userRepository.findByEmailAndIsDeletedFalse(senderEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", senderEmail));
        List<StudentProfile> students = recipients(request);
        if (students.isEmpty()) {
            throw new BadRequestException("No students match the chosen recipients");
        }
        List<Long> userIds = students.stream().map(s -> s.getUser().getId()).distinct().toList();
        boolean toApplicants = request.audience() == Audience.JOB_APPLICANTS;

        eventPublisher.publishEvent(new UserNotificationEvent(
                userIds,
                sender.getId(),
                request.title().trim(),
                request.message().trim(),
                NotificationType.ANNOUNCEMENT,
                NotificationPriority.NORMAL,
                toApplicants ? request.jobId() : null,
                toApplicants ? "/student/applications" : null,
                request.sendEmail()));

        auditService.record(sender, "NOTIFICATION_SEND", toApplicants ? "JOB" : "STUDENTS",
                toApplicants ? request.jobId() : null,
                "title=" + request.title().trim() + ", recipients=" + userIds.size() + ", email=" + request.sendEmail()
                        + ", scope=" + describeScope(request));
        log.info("Notification sent by user {} to {} student(s), email={}", sender.getId(), userIds.size(), request.sendEmail());
        return new Result(userIds.size(), request.sendEmail());
    }

    /** The students the request points at: live accounts only, each once. */
    List<StudentProfile> recipients(SendNotificationRequest request) {
        if (request.audience() == null) {
            throw new BadRequestException("Choose who receives the notification");
        }
        if (request.audience() == Audience.JOB_APPLICANTS) {
            if (request.jobId() == null) {
                throw new BadRequestException("Choose a job drive");
            }
            Job job = jobRepository.findById(request.jobId())
                    .filter(j -> !Boolean.TRUE.equals(j.getIsDeleted()))
                    .orElseThrow(() -> new ResourceNotFoundException("Job", "id", request.jobId()));
            Map<Long, StudentProfile> unique = new LinkedHashMap<>();
            for (JobApplication application : applicationRepository.findByJobId(job.getId())) {
                ApplicationStatus status = application.getStatus();
                boolean wanted = request.applicationStatus() != null
                        ? request.applicationStatus() == status
                        : status != ApplicationStatus.WITHDRAWN;
                StudentProfile student = application.getStudentProfile();
                if (wanted && isLive(student)) {
                    unique.putIfAbsent(student.getId(), student);
                }
            }
            return List.copyOf(unique.values());
        }
        if (request.audience() == Audience.STUDENT) {
            String regNo = request.registerNumber() == null ? "" : request.registerNumber().trim().toUpperCase(java.util.Locale.ROOT);
            if (regNo.isEmpty()) {
                throw new BadRequestException("Enter the student's register number");
            }
            StudentProfile student = studentProfileRepository.findByRollNo(regNo)
                    .filter(CustomNotificationService::isLive)
                    .orElseThrow(() -> new BadRequestException("No active student has register number " + regNo));
            return List.of(student);
        }
        return ProfileReminderService.filterByScope(studentProfileRepository.findActiveStudents(),
                request.department(), request.batch());
    }

    private static boolean isLive(StudentProfile student) {
        User user = student == null ? null : student.getUser();
        return user != null && !Boolean.TRUE.equals(user.getIsDeleted()) && !Boolean.FALSE.equals(user.getIsActive())
                && (student.getLifecycleStatus() == null
                    || student.getLifecycleStatus() == com.gces.placementcell.entity.enums.LifecycleStatus.ACTIVE);
    }

    private static String label(StudentProfile s) {
        String name = s.getFullName() == null || s.getFullName().isBlank() ? "Student" : s.getFullName().trim();
        return s.getRollNo() == null ? name : name + " (" + s.getRollNo() + ")";
    }

    private static String describeScope(SendNotificationRequest r) {
        if (r.audience() == Audience.JOB_APPLICANTS) {
            return "job " + r.jobId() + (r.applicationStatus() == null ? "" : " status " + r.applicationStatus());
        }
        if (r.audience() == Audience.STUDENT) {
            return "student " + (r.registerNumber() == null ? "" : r.registerNumber().trim().toUpperCase(java.util.Locale.ROOT));
        }
        String dept = r.department() == null || r.department().isBlank() ? "all departments" : r.department().trim();
        String batch = r.batch() == null || r.batch().isBlank() ? "all batches" : "batch " + r.batch().trim();
        return Objects.requireNonNull(dept) + ", " + batch;
    }
}
