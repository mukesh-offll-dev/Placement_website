package com.gces.placementcell.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Emails the reset link. A separate bean, so {@code @Async} applies and a slow or failing mail
 * server can neither delay the response nor tell the caller whether an account exists.
 *
 * Neither the link nor the token is ever logged.
 */
@Slf4j
@Component
public class PasswordResetMailer {

    private final EmailJsMailer mailer;
    private final String frontendUrl;
    private final long tokenMinutes;

    public PasswordResetMailer(EmailJsMailer mailer,
                               @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl,
                               @Value("${app.password-reset.token-minutes:30}") long tokenMinutes) {
        this.mailer = mailer;
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        this.tokenMinutes = Math.max(1, tokenMinutes);
    }

    public void sendResetEmail(String toEmail, String toName, String rawToken) {
        sendResetEmail(toEmail, toName, rawToken, null);
    }

    /** {@code signInEmail} is named in the mail when the link went to a recovery address instead of the sign-in one. */
    @Async
    public void sendResetEmail(String toEmail, String toName, String rawToken, String signInEmail) {
        if (!mailer.isConfigured()) {
            log.warn("A password reset was requested but email is not configured (RESEND_API_KEY or EMAILJS_*), so no email was sent.");
            return;
        }
        try {
            mailer.send(toEmail, toName, "Reset your GCE Srirangam placement portal password", buildBody(toName, rawToken, signInEmail));
        } catch (EmailJsMailer.EmailDeliveryException ex) {
            log.warn("Could not send a password reset email: {}", ex.getMessage());
        }
    }

    /** True when EmailJS is set up, so a code can actually be delivered. */
    public boolean canSend() {
        return mailer.isConfigured();
    }

    /**
     * Emails a student's 6-digit reset code, synchronously: the app tells the student where it went,
     * so it must know whether it was sent. The code is never logged.
     */
    public boolean sendResetCode(String toEmail, String toName, String code, long minutes) {
        if (!mailer.isConfigured()) {
            log.warn("A student asked for a reset code but email is not configured (RESEND_API_KEY or EMAILJS_*), so no email was sent.");
            return false;
        }
        try {
            mailer.send(toEmail, toName, "Your password reset code: " + code, buildCodeBody(code, minutes));
            return true;
        } catch (EmailJsMailer.EmailDeliveryException ex) {
            log.warn("Could not send a password reset code: {}", ex.getMessage());
            return false;
        }
    }

    String buildCodeBody(String code, long minutes) {
        // No greeting: the EmailJS template adds "Hello <to_name>,".
        return "We received a request to reset the password of your placement app account.\n\n"
                + "Your reset code is: " + code + "\n\n"
                + "Enter this code in the app (or on the website) with your new password.\n"
                + "It works once and expires in " + minutes + " minutes. Never share it with anyone, "
                + "including placement cell staff.\n"
                + "If you did not ask for this, ignore this email; your password stays the same.\n\n"
                + "GCE Srirangam Placement Cell\n";
    }

    String buildBody(String name, String rawToken) {
        return buildBody(name, rawToken, null);
    }

    String buildBody(String name, String rawToken, String signInEmail) {
        String signIn = signInEmail == null || signInEmail.isBlank() ? ""
                : "Your sign-in email for this account is: " + signInEmail.trim() + "\n\n";
        // No greeting: the EmailJS template adds "Hello <to_name>,".
        return "We received a request to reset the password of your placement portal account.\n\n"
                + "Reset your password: " + frontendUrl + "/reset-password?token=" + rawToken + "\n\n"
                + signIn
                + "This link works once and expires in " + tokenMinutes + " minutes.\n"
                + "If you did not ask for this, ignore this email; your password stays the same.\n\n"
                + "GCE Srirangam Placement Cell\n";
    }
}
