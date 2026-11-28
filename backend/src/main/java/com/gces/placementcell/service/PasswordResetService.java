package com.gces.placementcell.service;

import com.gces.placementcell.entity.PasswordResetToken;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.PasswordResetTokenRepository;
import com.gces.placementcell.repository.StudentProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.security.CustomUserDetailsService;
import com.gces.placementcell.security.TokenProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for managing secure, email-based password recovery.
 */
@Slf4j
@Service
public class PasswordResetService {

    public static final String GENERIC_FORGOT_PASSWORD_RESPONSE =
            "If an account exists with this email address, a password reset link has been sent.";

    private static final int TOKEN_EXPIRY_MINUTES = 15;
    private static final int MAX_REQUESTS_PER_WINDOW = 3;
    private static final long WINDOW_MS = 15 * 60_000L;

    private final UserRepository userRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenProvider tokenProvider;
    private final CustomUserDetailsService userDetailsService;
    private final EmailJsMailer emailJsMailer;
    private final String frontendUrl;

    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, RequestCounter> rateLimits = new ConcurrentHashMap<>();

    private record RequestCounter(int count, long windowStartMs) {}

    public PasswordResetService(UserRepository userRepository,
                                StudentProfileRepository studentProfileRepository,
                                PasswordResetTokenRepository passwordResetTokenRepository,
                                PasswordEncoder passwordEncoder,
                                TokenProvider tokenProvider,
                                CustomUserDetailsService userDetailsService,
                                EmailJsMailer emailJsMailer,
                                @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl) {
        this.userRepository = userRepository;
        this.studentProfileRepository = studentProfileRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.userDetailsService = userDetailsService;
        this.emailJsMailer = emailJsMailer;
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    /**
     * Handles public self-service forgot password requests.
     * Always returns the same generic response to prevent account enumeration.
     */
    @Transactional
    public String requestPasswordReset(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return GENERIC_FORGOT_PASSWORD_RESPONSE;
        }

        String email = rawEmail.trim().toLowerCase(Locale.ROOT);

        // Simple rate limiting per email target
        if (isRateLimited(email)) {
            log.warn("Password reset request rate-limited for target: {}", maskEmail(email));
            return GENERIC_FORGOT_PASSWORD_RESPONSE;
        }
        recordAttempt(email);

        // Look up user by email in users table or student profile
        User user = findCandidateUser(email);
        if (user == null || StudentIdentity.isPlaceholderEmail(user.getEmail())) {
            log.info("Password reset requested for non-existent or placeholder account: {}", maskEmail(email));
            return GENERIC_FORGOT_PASSWORD_RESPONSE;
        }

        createAndSendResetToken(user);
        return GENERIC_FORGOT_PASSWORD_RESPONSE;
    }

    /**
     * Admin-initiated password reset for any registered student or staff account.
     */
    @Transactional
    public void adminInitiatePasswordReset(Long userId) {
        User user = userRepository.findByIdAndIsDeletedFalse(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (user.getEmail() == null || user.getEmail().isBlank() || StudentIdentity.isPlaceholderEmail(user.getEmail())) {
            throw new BadRequestException("Cannot send reset email: user has no registered email address on file.");
        }

        createAndSendResetToken(user);
    }

    /**
     * Admin-initiated password reset for a student profile ID.
     */
    @Transactional
    public void adminInitiatePasswordResetForStudent(Long studentId) {
        StudentProfile profile = studentProfileRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found with id: " + studentId));

        User user = profile.getUser();
        if (user == null || Boolean.TRUE.equals(user.getIsDeleted())) {
            throw new ResourceNotFoundException("Active user account not found for student id: " + studentId);
        }

        String email = profile.getEmail() != null ? profile.getEmail() : user.getEmail();
        if (email == null || email.isBlank() || StudentIdentity.isPlaceholderEmail(email)) {
            throw new BadRequestException("Cannot send reset email: student has not completed setup and has no registered email.");
        }

        String name = profile.getFullName() != null && !profile.getFullName().isBlank()
                ? profile.getFullName()
                : resolveDisplayName(user);
        createAndSendResetToken(user, email, name);
    }

    /**
     * Resets the password using a valid, unexpired token.
     */
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadRequestException("Password reset token is required");
        }
        if (newPassword == null || newPassword.isBlank()) {
            throw new BadRequestException("New password is required");
        }

        String tokenHash = hashToken(rawToken.trim());
        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BadRequestException("Invalid or expired password reset link"));

        if (!resetToken.isValid()) {
            throw new BadRequestException("Invalid or expired password reset link. Please request a new one.");
        }

        User user = resetToken.getUser();
        if (user == null || Boolean.TRUE.equals(user.getIsDeleted()) || Boolean.FALSE.equals(user.getIsActive())) {
            throw new BadRequestException("Account associated with this reset link is inactive or disabled.");
        }

        // Validate password against length and character policy
        validatePassword(newPassword, user);

        // Update password
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        userRepository.save(user);

        // Mark token used and invalidate any other tokens for this user
        resetToken.setUsed(true);
        passwordResetTokenRepository.save(resetToken);
        passwordResetTokenRepository.invalidateAllForUser(user.getId());

        // Revoke cached authentication sessions
        userDetailsService.evict(user.getEmail());
        tokenProvider.evictUser(user.getId(), user.getEmail());

        log.info("Password successfully reset for user id: {}", user.getId());
    }

    private void createAndSendResetToken(User user) {
        createAndSendResetToken(user, user.getEmail(), resolveDisplayName(user));
    }

    private void createAndSendResetToken(User user, String recipientEmail, String recipientName) {
        // Invalidate prior unused tokens
        passwordResetTokenRepository.invalidateAllForUser(user.getId());

        // Generate cryptographically secure 32-byte token
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = hashToken(rawToken);

        LocalDateTime now = LocalDateTime.now();
        PasswordResetToken token = PasswordResetToken.builder()
                .user(user)
                .tokenHash(tokenHash)
                .expiresAt(now.plusMinutes(TOKEN_EXPIRY_MINUTES))
                .used(false)
                .createdAt(now)
                .build();
        passwordResetTokenRepository.save(token);

        // Send email
        String resetUrl = frontendUrl + "/reset-password?token=" + rawToken;
        sendPasswordResetEmail(recipientEmail, recipientName, resetUrl);
    }

    private void sendPasswordResetEmail(String toEmail, String toName, String resetUrl) {
        String subject = "Password Reset Request – Placement Portal";
        String body = String.format(
                """
                Hello,

                We received a request to reset your Placement Portal password.

                Click the link below to create a new password:
                %s

                This link expires in %d minutes and can only be used once.

                If you did not request this password reset, please ignore this email.

                Regards,
                Placement Portal Team
                """,
                resetUrl,
                TOKEN_EXPIRY_MINUTES
        );

        if (!emailJsMailer.isConfigured()) {
            log.warn("EmailJS is not configured on this server. Reset link was generated for {}.", maskEmail(toEmail));
            return;
        }

        try {
            emailJsMailer.send(toEmail, toName, subject, body);
            log.info("Password reset email sent to {}", maskEmail(toEmail));
        } catch (Exception ex) {
            log.error("Could not send password reset email to {}: {}", maskEmail(toEmail), ex.getMessage());
        }
    }

    private User findCandidateUser(String email) {
        return userRepository.findByEmailAndIsDeletedFalse(email)
                .or(() -> studentProfileRepository.findByEmail(email).map(StudentProfile::getUser)
                        .filter(u -> !Boolean.TRUE.equals(u.getIsDeleted())))
                .orElse(null);
    }

    private String resolveDisplayName(User user) {
        if (user.getStudentProfile() != null && user.getStudentProfile().getFullName() != null) {
            return user.getStudentProfile().getFullName();
        }
        if (user.getAdminProfile() != null && user.getAdminProfile().getName() != null) {
            return user.getAdminProfile().getName();
        }
        return "Student";
    }

    private void validatePassword(String newPassword, User user) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("Password cannot be longer than 72 bytes");
        }
        if (newPassword.length() < 8) {
            throw new BadRequestException("Password must be at least 8 characters");
        }
        if (!newPassword.matches(".*[A-Z].*")) {
            throw new BadRequestException("Password must contain at least one uppercase letter");
        }
        if (!newPassword.matches(".*[a-z].*")) {
            throw new BadRequestException("Password must contain at least one lowercase letter");
        }
        if (!newPassword.matches(".*\\d.*")) {
            throw new BadRequestException("Password must contain at least one digit");
        }
        if (user.getStudentProfile() != null && user.getStudentProfile().getRollNo() != null) {
            if (newPassword.equalsIgnoreCase(user.getStudentProfile().getRollNo())) {
                throw new BadRequestException("Your password cannot be your register number");
            }
        }
    }

    public static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private boolean isRateLimited(String email) {
        RequestCounter counter = rateLimits.get(email);
        if (counter == null) return false;
        long elapsed = System.currentTimeMillis() - counter.windowStartMs();
        if (elapsed > WINDOW_MS) {
            rateLimits.remove(email);
            return false;
        }
        return counter.count() >= MAX_REQUESTS_PER_WINDOW;
    }

    private void recordAttempt(String email) {
        long now = System.currentTimeMillis();
        rateLimits.compute(email, (k, v) -> {
            if (v == null || now - v.windowStartMs() > WINDOW_MS) {
                return new RequestCounter(1, now);
            }
            return new RequestCounter(v.count() + 1, v.windowStartMs());
        });
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        int atIndex = email.indexOf('@');
        String local = email.substring(0, atIndex);
        String domain = email.substring(atIndex);
        if (local.length() <= 2) {
            return local.charAt(0) + "***" + domain;
        }
        return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
    }
}
