package com.gces.placementcell.config;

import com.gces.placementcell.entity.AdminProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.AccountStatus;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.AdminProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.gces.placementcell.service.PasswordResetService;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

/**
 * Safe bootstrapping mechanism for the initial administrator.
 *
 * Runs on application startup. If no active administrator exists in the database,
 * seeds an initial admin account with credentials configured in application.properties.
 * If an admin already exists, this step is skipped.
 */
@Component
// Only creates the first admin on an empty database (never any jobs or students). It has its own switch so
// turning demo data off does not stop the first admin from being created; tests set it false.
@ConditionalOnProperty(name = "app.admin-init.enabled", havingValue = "true", matchIfMissing = true)
public class AdminDataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminDataInitializer.class);

    private final UserRepository userRepository;
    private final AdminProfileRepository adminProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetService passwordResetService;

    @Value("${app.admin.default-email:}")
    private String defaultEmail;

    @Value("${app.admin.default-password:}")
    private String defaultPassword;

    @Value("${app.admin.default-name:Administrator}")
    private String defaultName;

    public AdminDataInitializer(UserRepository userRepository,
                                AdminProfileRepository adminProfileRepository,
                                PasswordEncoder passwordEncoder,
                                PasswordResetService passwordResetService) {
        this.userRepository = userRepository;
        this.adminProfileRepository = adminProfileRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordResetService = passwordResetService;
    }

    @Override
    public void run(String... args) {
        if (userRepository.countByRoleAndIsDeletedFalse(UserRole.ADMIN) > 0) {
            log.debug("Admin account already exists in database. Bootstrapping skipped.");
            return;
        }
        String email = defaultEmail == null ? "" : defaultEmail.trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty()) {
            log.warn("No admin exists and app.admin.default-email is blank; no admin was created.");
            return;
        }
        // users.email is unique across all rows (including soft-deleted ones and other roles), so
        // inserting over an existing row would crash startup. Leave it for an operator instead.
        if (userRepository.findByEmail(email).isPresent()) {
            log.warn("No active admin exists, but {} already belongs to another account (deleted or non-admin). "
                    + "Default admin NOT created; set DEFAULT_ADMIN_EMAIL to an unused address or fix that row.", email);
            return;
        }

        // There is no built-in password. With DEFAULT_ADMIN_PASSWORD the operator chose it; without it the
        // account is created with a random password nobody knows, and a one-time link to set a real one
        // is emailed to DEFAULT_ADMIN_EMAIL (the same flow as "Forgot password"). Only the owner of that
        // mailbox can finish setting the account up.
        boolean operatorPassword = defaultPassword != null && !defaultPassword.isBlank();
        String initialPassword = operatorPassword ? defaultPassword : randomUnusablePassword();

        log.info("No active admin account found in database. Initializing default admin: {}", email);

        User adminUser = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(initialPassword))
                .role(UserRole.ADMIN)
                .accountStatus(AccountStatus.ACTIVE)
                .isActive(true)
                .isEmailVerified(true)
                .isDeleted(false)
                // The configured password is a bootstrap value: the admin must replace it at first sign-in.
                .mustChangePassword(true)
                .build();
        adminUser = userRepository.save(adminUser);

        adminProfileRepository.save(AdminProfile.builder()
                .user(adminUser)
                .name(defaultName)
                .designation("Administrator")
                .build());

        log.info("Default admin account created successfully.");
        if (!operatorPassword) {
            passwordResetService.requestReset(email);
            log.warn("DEFAULT_ADMIN_PASSWORD is not set: a link to choose the admin password was emailed to the configured "
                    + "admin address. If it does not arrive, check EMAILJS_* and APP_FRONTEND_URL, then use \"Forgot password\" "
                    + "on the admin sign-in page.");
        }
    }

    /** 32 random bytes, never shown or stored anywhere: the account cannot be signed into until a link sets a password. */
    private static String randomUnusablePassword() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
