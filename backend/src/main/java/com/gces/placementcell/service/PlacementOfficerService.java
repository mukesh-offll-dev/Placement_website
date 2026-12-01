package com.gces.placementcell.service;

import com.gces.placementcell.dto.request.CreateOfficerRequest;
import com.gces.placementcell.dto.request.UpdateOfficerRequest;
import com.gces.placementcell.dto.response.OfficerCredentialsResponse;
import com.gces.placementcell.dto.response.OfficerDto;
import com.gces.placementcell.entity.AdminProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.AccountStatus;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.exception.ConflictException;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.AdminProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.security.LoginAttemptLimiter;
import com.gces.placementcell.security.TokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Placement officer accounts, managed by an admin: create (with a chosen or generated first
 * password), edit, enable/disable, reset password and delete. Only PLACEMENT_OFFICER rows are ever
 * touched here, so an admin can never edit or remove another admin through this service. Passwords are
 * BCrypt-hashed, a generated one is returned once and never stored or logged in plain text, and
 * every change evicts the officer's cached session so it applies immediately. Deleting is a soft
 * delete: the jobs and history the officer created stay intact.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlacementOfficerService {

    private static final String DEFAULT_DESIGNATION = "Placement Officer";
    static final String ARCHIVED_PREFIX = "deleted-";
    static final String ARCHIVED_DOMAIN = "@deleted.invalid";

    private final UserRepository userRepository;
    private final AdminProfileRepository adminProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenProvider tokenProvider;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final AuditService auditService;
    private final AccountNoticeMailer noticeMailer;

    @Transactional(readOnly = true)
    public List<OfficerDto> list() {
        return userRepository.findByRoleAndIsDeletedFalse(UserRole.PLACEMENT_OFFICER).stream()
                .map(this::toDto)
                .sorted(Comparator.comparing((OfficerDto o) -> o.fullName() == null ? "" : o.fullName().toLowerCase(Locale.ROOT)))
                .toList();
    }

    @Transactional
    public OfficerCredentialsResponse create(CreateOfficerRequest request) {
        String email = requireFreeEmail(request.email(), null);
        boolean chosen = StringUtils.hasText(request.password());
        String password = chosen ? request.password() : TemporaryPasswords.generate();
        User user = userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .role(UserRole.PLACEMENT_OFFICER)
                .accountStatus(AccountStatus.ACTIVE)
                .isActive(true)
                .isEmailVerified(false)
                .isDeleted(false)
                .mustChangePassword(true)
                .build());
        adminProfileRepository.save(AdminProfile.builder()
                .user(user)
                .name(request.fullName().trim())
                .designation(designationOrDefault(request.designation()))
                .build());
        auditService.record("OFFICER_CREATE", "OFFICER", user.getId(), "email=" + email);
        log.info("Placement officer created: id={}", user.getId());
        return new OfficerCredentialsResponse(toDto(user), chosen ? null : password);
    }

    @Transactional
    public OfficerDto update(Long id, UpdateOfficerRequest request) {
        User user = find(id);
        String oldEmail = user.getEmail();
        String email = requireFreeEmail(request.email(), user.getId());
        boolean emailChanged = !email.equalsIgnoreCase(oldEmail);
        user.setEmail(email);
        try {
            // Flushed here so a concurrent request that took the same address surfaces as a clean 409.
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("The email " + email + " is already in use");
        }
        AdminProfile profile = adminProfileRepository.findByUserId(user.getId())
                .orElseGet(() -> AdminProfile.builder().user(user).build());
        profile.setName(request.fullName().trim());
        profile.setDesignation(designationOrDefault(request.designation()));
        adminProfileRepository.save(profile);
        tokenProvider.evictUser(user.getId(), oldEmail);
        tokenProvider.evictUser(user.getId(), email);
        String name = profile.getName();
        if (emailChanged) {
            // Changing the sign-in email ends the officer's sessions (the token names the old address) and is
            // recorded with both addresses; both mailboxes are told, so a mistaken or hostile change is noticed.
            auditService.record("OFFICER_EMAIL_CHANGE", "OFFICER", user.getId(), "from=" + oldEmail + ", to=" + email);
            AccountNoticeMailer.afterCommit(() -> {
                noticeMailer.sendEmailChanged(oldEmail, name, oldEmail, email, "by an administrator");
                noticeMailer.sendEmailChanged(email, name, oldEmail, email, "by an administrator");
            });
        }
        auditService.record("OFFICER_UPDATE", "OFFICER", user.getId(), "email=" + email);
        return toDto(user);
    }

    @Transactional
    public OfficerDto setEnabled(Long id, boolean enabled) {
        User user = find(id);
        user.setIsActive(enabled);
        user.setAccountStatus(enabled ? AccountStatus.ACTIVE : AccountStatus.INACTIVE);
        userRepository.save(user);
        tokenProvider.evictUser(user.getId(), user.getEmail());
        auditService.record(enabled ? "OFFICER_ENABLE" : "OFFICER_DISABLE", "OFFICER", user.getId(), null);
        return toDto(user);
    }

    @Transactional
    public OfficerCredentialsResponse resetPassword(Long id) {
        User user = find(id);
        String temporaryPassword = TemporaryPasswords.generate();
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);
        userRepository.save(user);
        loginAttemptLimiter.recordSuccess("em:" + user.getEmail());
        tokenProvider.evictUser(user.getId(), user.getEmail());
        auditService.record("OFFICER_RESET_PASSWORD", "OFFICER", user.getId(), "temporary password issued");
        return new OfficerCredentialsResponse(toDto(user), temporaryPassword);
    }

    /**
     * Deletes the officer. The row is kept (jobs and history point at it) but the account is closed and
     * its address is released: the email is replaced by a unique archive address, so it can be used
     * again for a new account. The original address stays in the audit log, with the actor and time.
     */
    @Transactional
    public void delete(Long id) {
        User user = find(id);
        String originalEmail = user.getEmail();
        String archivedEmail = ARCHIVED_PREFIX + user.getId() + ARCHIVED_DOMAIN;
        user.setEmail(archivedEmail);
        user.setIsDeleted(true);
        user.setIsActive(false);
        user.setAccountStatus(AccountStatus.INACTIVE);
        userRepository.save(user);
        tokenProvider.evictUser(user.getId(), originalEmail);
        tokenProvider.evictUser(user.getId(), archivedEmail);
        auditService.record("OFFICER_DELETE", "OFFICER", user.getId(), "email=" + originalEmail + ", archivedAs=" + archivedEmail);
        log.info("Placement officer deleted: id={}", user.getId());
    }

    private User find(Long id) {
        return userRepository.findByIdAndIsDeletedFalse(id)
                .filter(u -> UserRole.PLACEMENT_OFFICER.equals(u.getRole()))
                .orElseThrow(() -> new ResourceNotFoundException("Placement officer", "id", id));
    }

    private OfficerDto toDto(User user) {
        AdminProfile profile = adminProfileRepository.findByUserId(user.getId()).orElse(null);
        String name = profile != null && StringUtils.hasText(profile.getName())
                ? profile.getName()
                : user.getEmail().split("@")[0];
        String designation = profile != null && StringUtils.hasText(profile.getDesignation())
                ? profile.getDesignation() : DEFAULT_DESIGNATION;
        return OfficerDto.of(user, name, designation);
    }

    private String requireFreeEmail(String raw, Long selfUserId) {
        String email = raw.trim().toLowerCase(Locale.ROOT);
        if (StudentIdentity.isPlaceholderEmail(email)) {
            throw new BadRequestException("Enter a real email address");
        }
        boolean taken = userRepository.findAllByEmailIgnoreCase(email).stream()
                .anyMatch(other -> selfUserId == null || !other.getId().equals(selfUserId));
        if (taken) {
            throw new ConflictException("The email " + email + " is already in use");
        }
        return email;
    }

    private static String designationOrDefault(String value) {
        return value == null || value.isBlank() ? DEFAULT_DESIGNATION : value.trim();
    }
}
