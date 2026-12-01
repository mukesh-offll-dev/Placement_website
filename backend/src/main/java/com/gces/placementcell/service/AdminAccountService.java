package com.gces.placementcell.service;

import com.gces.placementcell.dto.request.ChangeDisplayNameRequest;
import com.gces.placementcell.dto.request.ChangeRecoveryEmailRequest;
import com.gces.placementcell.dto.response.AdminAccountDto;
import com.gces.placementcell.entity.AdminProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.exception.ConflictException;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.AdminProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * The admin's own account settings beyond email and password: the recovery email. If the admin
 * forgets their sign-in email or loses that mailbox, a reset link can be requested with the recovery
 * email instead (see {@link PasswordResetService}); only someone who controls that mailbox gets the link.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAccountService {

    private final UserRepository userRepository;
    private final AdminProfileRepository adminProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final AccountNoticeMailer noticeMailer;

    @Transactional(readOnly = true)
    public AdminAccountDto get(String email) {
        User user = admin(email);
        AdminProfile profile = adminProfileRepository.findByUserId(user.getId()).orElse(null);
        return new AdminAccountDto(user.getEmail(),
                profile != null ? profile.getName() : null,
                profile != null ? profile.getContactEmail() : null);
    }

    @Transactional
    public AdminAccountDto setRecoveryEmail(String email, ChangeRecoveryEmailRequest request) {
        User user = admin(email);
        // A 400, not a 401: the client treats 401 as "session expired" and signs the user out.
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }
        String recovery = StringUtils.hasText(request.recoveryEmail())
                ? request.recoveryEmail().trim().toLowerCase(Locale.ROOT) : null;
        if (recovery != null) {
            if (StudentIdentity.isUndeliverableEmail(recovery)) {
                throw new BadRequestException("Enter a real email address");
            }
            if (recovery.equalsIgnoreCase(user.getEmail())) {
                throw new BadRequestException("The recovery email must be different from your sign-in email");
            }
            boolean taken = adminProfileRepository.findAllByContactEmailIgnoreCase(recovery).stream()
                    .anyMatch(p -> !p.getUser().getId().equals(user.getId()));
            if (taken) {
                throw new ConflictException("That recovery email is already used by another account");
            }
        }
        AdminProfile profile = adminProfileRepository.findByUserId(user.getId())
                .orElseGet(() -> AdminProfile.builder()
                        .user(user)
                        .name(user.getEmail().split("@")[0])
                        .designation("Administrator")
                        .build());
        profile.setContactEmail(recovery);
        adminProfileRepository.save(profile);
        auditService.record(recovery == null ? "ADMIN_RECOVERY_EMAIL_REMOVED" : "ADMIN_RECOVERY_EMAIL_SET",
                "USER", user.getId(), recovery == null ? null : "recovery=" + recovery);
        if (recovery != null) {
            String name = profile.getName();
            AccountNoticeMailer.afterCommit(() -> noticeMailer.sendRecoveryEmailSet(recovery, name, user.getEmail()));
        }
        return new AdminAccountDto(user.getEmail(), profile.getName(), recovery);
    }

    /** Changes the name shown beside the avatar and in greetings. No password needed: it grants nothing. */
    @Transactional
    public AdminAccountDto setName(String email, ChangeDisplayNameRequest request) {
        User user = admin(email);
        String name = request.name().trim().replaceAll("\\s+", " ");
        if (name.length() < 2) {
            throw new BadRequestException("Name must be at least 2 characters");
        }
        AdminProfile profile = adminProfileRepository.findByUserId(user.getId())
                .orElseGet(() -> AdminProfile.builder()
                        .user(user)
                        .designation("Administrator")
                        .build());
        String before = profile.getName();
        profile.setName(name);
        adminProfileRepository.save(profile);
        auditService.record("ADMIN_NAME_CHANGE", "USER", user.getId(), "from=" + before + ", to=" + name);
        return new AdminAccountDto(user.getEmail(), name, profile.getContactEmail());
    }

    private User admin(String email) {
        return userRepository.findByEmailAndIsDeletedFalse(email)
                .filter(u -> UserRole.ADMIN.equals(u.getRole()))
                .orElseThrow(() -> new ResourceNotFoundException("Admin account not found"));
    }
}
