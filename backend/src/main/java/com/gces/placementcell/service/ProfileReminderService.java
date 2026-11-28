package com.gces.placementcell.service;

import com.gces.placementcell.dto.response.IncompleteStudentDto;
import com.gces.placementcell.dto.response.ProfileReminderResultDto;
import com.gces.placementcell.dto.response.ProfileReminderStatsDto;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.NotificationPriority;
import com.gces.placementcell.entity.enums.NotificationType;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.StudentProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Reminds students to finish their profile, in the app and by email.
 *
 * A student is reminded when they have completed first-login setup, their profile is still
 * incomplete, and they have not been reminded within the interval (a week by default), so nobody
 * is emailed every day. Delivery goes through {@link NotificationDispatcher}, which sends after the
 * transaction commits and never fails the caller if mail is down.
 */
@Slf4j
@Service
public class ProfileReminderService {

    private final StudentProfileRepository studentProfileRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final NotificationDispatcher notificationDispatcher;
    private final boolean enabled;
    private final long intervalDays;

    @Autowired
    public ProfileReminderService(StudentProfileRepository studentProfileRepository,
                                  UserRepository userRepository,
                                  ApplicationEventPublisher eventPublisher,
                                  @Lazy NotificationDispatcher notificationDispatcher,
                                  @Value("${app.profile-reminder.enabled:true}") boolean enabled,
                                  @Value("${app.profile-reminder.interval-days:7}") long intervalDays) {
        this.studentProfileRepository = studentProfileRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
        this.notificationDispatcher = notificationDispatcher;
        this.enabled = enabled;
        this.intervalDays = Math.max(1, intervalDays);
    }

    public ProfileReminderService(StudentProfileRepository studentProfileRepository,
                                  UserRepository userRepository,
                                  ApplicationEventPublisher eventPublisher,
                                  boolean enabled,
                                  long intervalDays) {
        this(studentProfileRepository, userRepository, eventPublisher, null, enabled, intervalDays);
    }

    /** Runs daily; the hour is configurable with app.profile-reminder.cron. */
    @Scheduled(cron = "${app.profile-reminder.cron:0 0 10 * * *}")
    public void sendScheduledReminders() {
        if (!enabled) {
            return;
        }
        try {
            int sent = sendReminders();
            log.info("Profile reminders: {} student(s) reminded", sent);
        } catch (RuntimeException ex) {
            log.error("Profile reminders failed: {}", ex.getMessage(), ex);
        }
    }

    /** Reminds every student who is due one. Returns how many were reminded. */
    @Transactional
    public int sendReminders() {
        Long senderId = findSenderAdminId();
        if (senderId == null) {
            log.warn("Profile reminders skipped: no active admin account to send them from.");
            return 0;
        }

        LocalDateTime now = LocalDateTime.now();
        List<StudentProfile> due = studentProfileRepository.findNeedingProfileReminder(now.minusDays(intervalDays));
        int reminded = 0;
        for (StudentProfile profile : due) {
            List<String> missing = missingItems(profile);
            if (missing.isEmpty()) {
                continue;
            }
            int percent = calculateCompletionPercent(profile, missing);
            eventPublisher.publishEvent(new UserNotificationEvent(
                    List.of(profile.getUser().getId()),
                    senderId,
                    "Complete your placement profile",
                    "Your profile is " + percent + "% complete. Still missing: "
                            + String.join(", ", missing)
                            + ". A complete profile helps you qualify for more placement drives.",
                    NotificationType.GENERAL,
                    NotificationPriority.NORMAL,
                    null,
                    "/student/profile",
                    true));
            profile.setProfileReminderSentAt(now);
            studentProfileRepository.save(profile);
            reminded++;
        }
        return reminded;
    }

    /** Get real-time overview statistics for profile completion across all active students. */
    @Transactional(readOnly = true)
    public ProfileReminderStatsDto getProfileReminderStats() {
        List<StudentProfile> active = studentProfileRepository.findAllActiveWithUser();
        long totalStudents = active.size();
        long incompleteProfiles = 0;

        for (StudentProfile profile : active) {
            List<String> missing = missingItems(profile);
            if (!missing.isEmpty()) {
                incompleteProfiles++;
            }
        }

        long completedProfiles = totalStudents - incompleteProfiles;
        double completionRate = totalStudents > 0
                ? Math.round(((double) completedProfiles / totalStudents) * 1000.0) / 10.0
                : 0.0;

        return ProfileReminderStatsDto.builder()
                .totalStudents(totalStudents)
                .completedProfiles(completedProfiles)
                .incompleteProfiles(incompleteProfiles)
                .completionRate(completionRate)
                .build();
    }

    /** Get the list of all active students with incomplete profiles. */
    @Transactional(readOnly = true)
    public List<IncompleteStudentDto> getIncompleteStudents() {
        List<StudentProfile> active = studentProfileRepository.findAllActiveWithUser();
        List<IncompleteStudentDto> list = new ArrayList<>();

        for (StudentProfile profile : active) {
            List<String> missing = missingItems(profile);
            if (missing.isEmpty()) {
                continue;
            }
            int percent = calculateCompletionPercent(profile, missing);
            list.add(IncompleteStudentDto.builder()
                    .studentId(profile.getId())
                    .userId(profile.getUser() != null ? profile.getUser().getId() : null)
                    .fullName(profile.getFullName())
                    .rollNo(profile.getRollNo())
                    .email(StudentIdentity.visibleEmail(profile.getEmail()))
                    .phone(profile.getPhone())
                    .department(profile.getDepartment() != null ? profile.getDepartment() : profile.getDepartmentCode())
                    .batch(profile.getBatch())
                    .profileCompletionPercent(percent)
                    .missingFields(missing)
                    .lastReminderSentAt(profile.getProfileReminderSentAt())
                    .build());
        }
        return list;
    }

    /**
     * Manually triggers profile reminders to incomplete students with detailed delivery report.
     * If targetStudentIds is provided, only those students are reminded; otherwise all incomplete students.
     */
    @Transactional
    public ProfileReminderResultDto sendManualReminders(List<Long> targetStudentIds) {
        Long senderId = findSenderAdminId();
        if (senderId == null) {
            log.warn("Profile reminders skipped: no active admin or placement officer account to send them from.");
            return ProfileReminderResultDto.builder()
                    .remindedCount(0)
                    .notificationsCreated(0)
                    .emailsSent(0)
                    .emailsFailed(0)
                    .skippedCount(0)
                    .message("No active administrator account found to send reminders from.")
                    .build();
        }

        List<StudentProfile> profiles;
        if (targetStudentIds != null && !targetStudentIds.isEmpty()) {
            profiles = studentProfileRepository.findAllActiveByIdsWithUser(targetStudentIds);
        } else {
            profiles = studentProfileRepository.findAllActiveWithUser();
        }

        LocalDateTime now = LocalDateTime.now();
        int remindedCount = 0;
        int notificationsCreated = 0;
        int emailsSent = 0;
        int emailsFailed = 0;
        int skippedCount = 0;

        for (StudentProfile profile : profiles) {
            List<String> missing = missingItems(profile);
            if (missing.isEmpty()) {
                skippedCount++;
                continue;
            }

            int percent = calculateCompletionPercent(profile, missing);
            UserNotificationEvent event = new UserNotificationEvent(
                    List.of(profile.getUser().getId()),
                    senderId,
                    "Complete your placement profile",
                    "Your profile is " + percent + "% complete. Still missing: "
                            + String.join(", ", missing)
                            + ". A complete profile helps you qualify for more placement drives.",
                    NotificationType.GENERAL,
                    NotificationPriority.NORMAL,
                    null,
                    "/student/profile",
                    true
            );

            if (notificationDispatcher != null) {
                NotificationDispatcher.DispatchResult result = notificationDispatcher.dispatchDetailed(event);
                notificationsCreated += result.inAppStored();
                emailsSent += result.emailsSent();
                emailsFailed += result.emailsFailed();
            } else if (eventPublisher != null) {
                eventPublisher.publishEvent(event);
                notificationsCreated++;
            }

            profile.setProfileReminderSentAt(now);
            studentProfileRepository.save(profile);
            remindedCount++;
        }

        String msg = remindedCount == 0
                ? "No eligible incomplete profiles to remind."
                : String.format("Sent reminders to %d student(s). In-app notifications: %d, emails sent: %d, emails failed: %d.",
                        remindedCount, notificationsCreated, emailsSent, emailsFailed);

        return ProfileReminderResultDto.builder()
                .remindedCount(remindedCount)
                .notificationsCreated(notificationsCreated)
                .emailsSent(emailsSent)
                .emailsFailed(emailsFailed)
                .skippedCount(skippedCount)
                .message(msg)
                .build();
    }

    private Long findSenderAdminId() {
        return userRepository.findByRoleAndIsActiveTrueAndIsDeletedFalse(UserRole.ADMIN).stream()
                .map(User::getId)
                .findFirst()
                .or(() -> userRepository.findByRoleAndIsActiveTrueAndIsDeletedFalse(UserRole.PLACEMENT_OFFICER).stream()
                        .map(User::getId)
                        .findFirst())
                .orElse(null);
    }

    /** The profile details a placement cell needs that this student has not filled in yet. */
    public static List<String> missingItems(StudentProfile profile) {
        List<String> missing = new ArrayList<>();
        if (isBlank(profile.getFullName()) || (profile.getRollNo() != null && profile.getFullName().equalsIgnoreCase(profile.getRollNo()))) {
            missing.add("full name");
        }
        if (isBlank(profile.getEmail()) || StudentIdentity.isPlaceholderEmail(profile.getEmail())) {
            missing.add("email");
        }
        if (isBlank(profile.getPhone())) {
            missing.add("phone number");
        }
        if (isBlank(profile.getDepartment()) && isBlank(profile.getDepartmentCode())) {
            missing.add("department");
        }
        if (isBlank(profile.getBatch())) {
            missing.add("batch");
        }
        if (profile.getCgpa() == null) {
            missing.add("CGPA");
        }
        if (isBlank(profile.getResumeUrl())) {
            missing.add("resume");
        }
        return missing;
    }

    public static int calculateCompletionPercent(StudentProfile profile, List<String> missing) {
        if (missing == null || missing.isEmpty()) {
            return 100;
        }
        int total = 7;
        int filled = Math.max(0, total - missing.size());
        return (int) Math.round((filled * 100.0) / total);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
