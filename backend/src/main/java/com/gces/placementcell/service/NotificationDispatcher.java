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

    public record DispatchResult(int inAppStored, int emailsSent, int emailsFailed) {}

    /** Returns how many users received the in-app notification. Public so async callers can reuse it. */
    public int dispatch(UserNotificationEvent event) {
        return dispatchDetailed(event).inAppStored();
    }

    /** Delivers in-app notification and email, returning detailed counts. */
    public DispatchResult dispatchDetailed(UserNotificationEvent event) {
        if (event.recipientUserIds() == null || event.recipientUserIds().isEmpty()) {
            return new DispatchResult(0, 0, 0);
        }
        List<String> emails = transactionTemplate.execute(status -> store(event));
        if (emails == null || emails.isEmpty()) {
            return new DispatchResult(0, 0, 0);
        }
        int sent = 0;
        int failed = 0;
        if (event.sendEmail()) {
            int[] stats = sendEmails(event, emails);
            sent = stats[0];
            failed = stats[1];
        }
        return new DispatchResult(emails.size(), sent, failed);
    }

    /** Saves the notification and its recipient rows; returns the recipients' email addresses. */
    private List<String> store(UserNotificationEvent event) {
        User creator = userRepository.findById(event.createdByUserId()).orElse(null);
        if (creator == null) {
            log.warn("Notification '{}' skipped: creating user {} not found.", event.title(), event.createdByUserId());
            return List.of();
        }
        List<User> recipients = userRepository.findAllById(new HashSet<>(event.recipientUserIds())).stream()
                .filter(u -> !Boolean.TRUE.equals(u.getIsDeleted()) && !Boolean.FALSE.equals(u.getIsActive()))
                .toList();
        if (recipients.isEmpty()) {
            return List.of();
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
                .build();
        if (event.relatedJobId() != null) {
            notification.setRelatedJob(jobRepository.getReferenceById(event.relatedJobId()));
        }
        recipients.forEach(notification::addRecipient);
        notificationRepository.save(notification);

        // Everyone gets the in-app notification; the emails skip a student's stand-in address.
        return recipients.stream().map(User::getEmail).filter(Objects::nonNull).toList();
    }

    private int[] sendEmails(UserNotificationEvent event, List<String> emails) {
        if (!mailEnabled) {
            log.info("Notification '{}' stored in-app; email is disabled (app.mail.enabled=false).", event.title());
            return new int[]{0, 0};
        }
        if (!mailer.isConfigured()) {
            log.warn("Notification '{}' stored in-app but EmailJS is not configured.", event.title());
            return new int[]{0, 0};
        }

        int sent = 0;
        int failed = 0;
        for (String email : emails) {
            if (StudentIdentity.isPlaceholderEmail(email)) {
                continue;
            }
            try {
                // Titles carry user-typed text (company, role); the mailer keeps the subject on one line.
                mailer.send(email, null, singleLine(event.title()), buildBody(event));
                sent++;
            } catch (Exception ex) {
                failed++;
                log.warn("Could not email notification '{}' to a recipient: {}", event.title(), ex.getMessage());
            }
        }
        log.info("Notification '{}' emails: {} sent, {} failed.", event.title(), sent, failed);
        return new int[]{sent, failed};
    }

    private String buildBody(UserNotificationEvent event) {
        StringBuilder body = new StringBuilder("Hello,\n\n").append(event.message()).append('\n');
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
