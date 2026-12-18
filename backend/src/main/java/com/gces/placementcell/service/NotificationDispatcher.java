package com.gces.placementcell.service;

import com.gces.placementcell.entity.Notification;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.NotificationStatus;
import com.gces.placementcell.entity.enums.TargetAudience;
import com.gces.placementcell.repository.JobRepository;
import com.gces.placementcell.repository.NotificationRepository;
import com.gces.placementcell.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Delivers a {@link UserNotificationEvent}: one in-app notification (shown in the bell and the
 * Notifications page) per recipient, plus the same text by email when the event asks for it.
 *
 * Runs after the publishing transaction commits and off the request thread, so a failing mail
 * server, or a bad recipient, can never fail the action that triggered the notification.
 * The in-app row is written first and does not depend on mail being configured.
 */
@Service
@Slf4j
public class NotificationDispatcher {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final JobRepository jobRepository;
    private final TransactionTemplate transactionTemplate;
    private final EmailJsMailer mailer;
    private final boolean mailEnabled;
    private final String frontendUrl;
    /** Optional: push to the student mobile app. Set by Spring; absent in plain unit tests. */
    private PushNotificationService pushService;

    /** Optional: real-time reload signals to open screens. Absent in plain unit tests. */
    private com.gces.placementcell.security.SessionEvents sessionEvents;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSessionEvents(com.gces.placementcell.security.SessionEvents sessionEvents) {
        this.sessionEvents = sessionEvents;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPushService(PushNotificationService pushService) {
        this.pushService = pushService;
    }

    public NotificationDispatcher(NotificationRepository notificationRepository,
                                  UserRepository userRepository,
                                  JobRepository jobRepository,
                                  TransactionTemplate transactionTemplate,
                                  EmailJsMailer mailer,
                                  @Value("${app.mail.enabled:false}") boolean mailEnabled,
                                  @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.jobRepository = jobRepository;
        this.transactionTemplate = transactionTemplate;
        this.mailer = mailer;
        this.mailEnabled = mailEnabled;
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    /** Off by default: students get notifications in the app and as phone pushes, not by email. */
    @Value("${app.mail.student-emails:false}")
    private boolean emailStudents;

    void setEmailStudents(boolean emailStudents) {
        this.emailStudents = emailStudents;
    }

    /** fallbackExecution: callers that are not inside a transaction still get delivery. */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNotification(UserNotificationEvent event) {
        try {
            dispatch(event);
        } catch (RuntimeException ex) {
            log.error("Notification '{}' could not be delivered: {}", event.title(), ex.getMessage(), ex);
        }
    }

    /** Returns how many users received the in-app notification. Public so async callers can reuse it. */
    public int dispatch(UserNotificationEvent event) {
        if (event.recipientUserIds() == null || event.recipientUserIds().isEmpty()) {
            return 0;
        }
        Stored stored = transactionTemplate.execute(status -> store(event));
        if (stored == null || stored.recipientIds().isEmpty()) {
            return 0;
        }
        // Fastest first: open screens reload, then the phone push, then the (slow) emails.
        if (sessionEvents != null) {
            LiveUpdates.topicsFor(event.type()).forEach(topic -> sessionEvents.sendChange(stored.recipientIds(), topic));
        }
        pushToStudents(event, stored);
        if (event.sendEmail()) {
            sendEmails(event, stored.emails());
        }
        return stored.recipientIds().size();
    }

    /** What store() saved: the recipients' addresses, the students among them, and the notification id. */
    private record Stored(List<Long> recipientIds, List<String> emails, List<Long> studentIds, Long notificationId) {
        static final Stored NONE = new Stored(List.of(), List.of(), List.of(), null);
    }

    /** Also pushes the notification to the student mobile app (does nothing until Firebase is configured). */
    private void pushToStudents(UserNotificationEvent event, Stored stored) {
        if (pushService == null || !pushService.isConfigured() || stored.studentIds().isEmpty()) {
            return;
        }
        java.util.Map<String, String> data = new java.util.LinkedHashMap<>();
        data.put("type", String.valueOf(event.type()));
        if (stored.notificationId() != null) data.put("notificationId", String.valueOf(stored.notificationId()));
        if (event.linkPath() != null && !event.linkPath().isBlank()) data.put("actionUrl", event.linkPath().trim());
        if (event.relatedJobId() != null) data.put("jobId", String.valueOf(event.relatedJobId()));
        pushService.push(stored.studentIds(), truncate(singleLine(event.title()), 200),
                truncate(event.message(), 1000), data);
    }

    /** Saves the notification and its recipient rows. */
    private Stored store(UserNotificationEvent event) {
        User creator = userRepository.findById(event.createdByUserId()).orElse(null);
        if (creator == null) {
            log.warn("Notification '{}' skipped: creating user {} not found.", event.title(), event.createdByUserId());
            return Stored.NONE;
        }
        List<User> recipients = userRepository.findAllById(new HashSet<>(event.recipientUserIds())).stream()
                .filter(u -> !Boolean.TRUE.equals(u.getIsDeleted()) && !Boolean.FALSE.equals(u.getIsActive()))
                .toList();
        if (recipients.isEmpty()) {
            return Stored.NONE;
        }

        LocalDateTime now = LocalDateTime.now();
        Notification notification = Notification.builder()
                .title(truncate(singleLine(event.title()), 200))
                .message(truncate(event.message(), 4000))
                .notificationType(event.type())
                .priority(event.priority())
                .targetAudience(TargetAudience.SPECIFIC_USERS)
                .status(NotificationStatus.PUBLISHED)
                .createdBy(creator)
                .publishedAt(now)
                .actionUrl(event.linkPath() == null || event.linkPath().isBlank()
                        ? null : truncate(event.linkPath().trim(), 255))
                .build();
        if (event.relatedJobId() != null) {
            notification.setRelatedJob(jobRepository.getReferenceById(event.relatedJobId()));
        }
        recipients.forEach(notification::addRecipient);
        notificationRepository.save(notification);

        // Everyone gets the in-app notification; the emails skip a student's stand-in address.
        return new Stored(
                recipients.stream().map(User::getId).toList(),
                // Students are reached in-app and by phone push; they get no notification emails
                // unless app.mail.student-emails is turned on. Staff still get theirs.
                recipients.stream()
                        .filter(u -> emailStudents || !com.gces.placementcell.entity.enums.UserRole.STUDENT.equals(u.getRole()))
                        .map(User::getEmail).filter(Objects::nonNull).toList(),
                recipients.stream().filter(u -> com.gces.placementcell.entity.enums.UserRole.STUDENT.equals(u.getRole()))
                        .map(User::getId).toList(),
                notification.getId());
    }

    private void sendEmails(UserNotificationEvent event, List<String> emails) {
        if (!mailEnabled) {
            log.info("Notification '{}' stored in-app; email is disabled (app.mail.enabled=false).", event.title());
            return;
        }
        if (!mailer.isConfigured()) {
            log.warn("Notification '{}' stored in-app but EmailJS is not configured.", event.title());
            return;
        }

        int sent = 0;
        int failed = 0;
        for (String email : emails) {
            // Stand-in student addresses and generated faculty addresses (*.gces.local) are never emailed.
            if (StudentIdentity.isUndeliverableEmail(email)) {
                continue;
            }
            try {
                // Titles carry user-typed text (company, role); the mailer keeps the subject on one line.
                mailer.send(email, null, singleLine(event.title()), buildBody(event));
                sent++;
            } catch (EmailJsMailer.EmailDeliveryException ex) {
                failed++;
                log.warn("Could not email notification '{}' to a recipient: {}", event.title(), ex.getMessage());
            }
        }
        log.info("Notification '{}' emails: {} sent, {} failed.", event.title(), sent, failed);
    }

    private String buildBody(UserNotificationEvent event) {
        // No greeting: the EmailJS template adds "Hello <to_name>,".
        StringBuilder body = new StringBuilder(event.message()).append('\n');
        if (event.linkPath() != null && !event.linkPath().isBlank()) {
            body.append("\nOpen in the portal: ").append(frontendUrl).append(event.linkPath()).append('\n');
        }
        body.append("\nGCE Srirangam Placement Cell\n");
        return body.toString();
    }

    private static String singleLine(String value) {
        return value == null ? "" : value.replaceAll("[\\r\\n]+", " ").trim();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
