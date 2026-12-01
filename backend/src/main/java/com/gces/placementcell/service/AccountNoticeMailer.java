package com.gces.placementcell.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Security notices about an account: its sign-in email changed, or a recovery address was set.
 * A separate bean so {@code @Async} applies; a slow or failing mail server never delays or fails the
 * change itself. Messages carry no password and no link.
 */
@Slf4j
@Component
public class AccountNoticeMailer {

    private final EmailJsMailer mailer;

    public AccountNoticeMailer(EmailJsMailer mailer) {
        this.mailer = mailer;
    }

    /** Tells one address that the account's sign-in email changed. Safe to call with a null address. */
    @Async
    public void sendEmailChanged(String toEmail, String toName, String oldEmail, String newEmail, String changedBy) {
        send(toEmail, toName, "Your placement portal sign-in email was changed",
                "Hello" + greeting(toName) + ",\n\n"
                        + "The sign-in email of a GCE Srirangam placement portal account was changed " + changedBy + ".\n\n"
                        + "Previous email: " + oldEmail + "\n"
                        + "New email: " + newEmail + "\n\n"
                        + "From now on sign in with the new email. If you did not expect this change, contact the placement cell administrator immediately.\n\n"
                        + "GCE Srirangam Placement Cell\n");
    }

    /** Tells an address that it was registered as the recovery address of an admin account. */
    @Async
    public void sendRecoveryEmailSet(String toEmail, String toName, String accountEmail) {
        send(toEmail, toName, "Recovery email registered for the placement portal",
                "Hello" + greeting(toName) + ",\n\n"
                        + "This address was registered as the recovery email for the placement portal account " + accountEmail + ".\n"
                        + "If the account owner forgets their password or sign-in email, a reset link is sent here after the owner asks for one.\n\n"
                        + "If this is unexpected, contact the placement cell administrator.\n\n"
                        + "GCE Srirangam Placement Cell\n");
    }

    /** Runs the task after the surrounding transaction commits (or at once when there is none). */
    public static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private void send(String toEmail, String toName, String subject, String body) {
        if (toEmail == null || toEmail.isBlank() || StudentIdentity.isUndeliverableEmail(toEmail)) {
            return;
        }
        if (!mailer.isConfigured()) {
            log.warn("An account notice could not be emailed because EmailJS is not configured (EMAILJS_*).");
            return;
        }
        try {
            mailer.send(toEmail, toName, subject, body);
        } catch (EmailJsMailer.EmailDeliveryException ex) {
            log.warn("Could not send an account notice email: {}", ex.getMessage());
        }
    }

    private static String greeting(String name) {
        return name == null || name.isBlank() ? "" : " " + name.trim();
    }
}
