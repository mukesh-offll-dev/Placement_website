package com.gces.placementcell.service;

import com.gces.placementcell.entity.PasswordResetToken;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.exception.BadRequestException;
import com.gces.placementcell.repository.PasswordResetTokenRepository;
import com.gces.placementcell.repository.StudentProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.security.CustomUserDetailsService;
import com.gces.placementcell.security.TokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordResetService Unit Tests")
class PasswordResetServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private StudentProfileRepository studentProfileRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private TokenProvider tokenProvider;

    @Mock
    private CustomUserDetailsService userDetailsService;

    @Mock
    private EmailJsMailer emailJsMailer;

    private PasswordResetService passwordResetService;

    private User testUser;

    @BeforeEach
    void setUp() {
        passwordResetService = new PasswordResetService(
                userRepository,
                studentProfileRepository,
                passwordResetTokenRepository,
                passwordEncoder,
                tokenProvider,
                userDetailsService,
                emailJsMailer,
                "http://localhost:5173"
        );

        testUser = User.builder()
                .id(100L)
                .email("student@gces.edu")
                .role(UserRole.STUDENT)
                .isActive(true)
                .isDeleted(false)
                .passwordHash("hashedOldPassword")
                .build();
    }

    @Test
    @DisplayName("requestPasswordReset returns generic response for valid user and dispatches email")
    void testRequestPasswordResetSuccess() {
        when(userRepository.findByEmailAndIsDeletedFalse("student@gces.edu"))
                .thenReturn(Optional.of(testUser));
        when(emailJsMailer.isConfigured()).thenReturn(true);
        doNothing().when(emailJsMailer).send(anyString(), anyString(), anyString(), anyString());

        String result = passwordResetService.requestPasswordReset("student@gces.edu");

        assertThat(result).isEqualTo(PasswordResetService.GENERIC_FORGOT_PASSWORD_RESPONSE);
        verify(passwordResetTokenRepository).invalidateAllForUser(100L);
        verify(passwordResetTokenRepository).save(any(PasswordResetToken.class));
        verify(emailJsMailer).send(eq("student@gces.edu"), anyString(), anyString(), contains("reset-password?token="));
    }

    @Test
    @DisplayName("requestPasswordReset returns generic response even when user does not exist")
    void testRequestPasswordResetUserNotFound() {
        when(userRepository.findByEmailAndIsDeletedFalse("nonexistent@gces.edu"))
                .thenReturn(Optional.empty());
        when(studentProfileRepository.findByEmail("nonexistent@gces.edu"))
                .thenReturn(Optional.empty());

        String result = passwordResetService.requestPasswordReset("nonexistent@gces.edu");

        assertThat(result).isEqualTo(PasswordResetService.GENERIC_FORGOT_PASSWORD_RESPONSE);
        verify(passwordResetTokenRepository, never()).save(any());
        verify(emailJsMailer, never()).send(any(), any(), any(), any());
    }

    @Test
    @DisplayName("requestPasswordReset does not send email for placeholder student email")
    void testRequestPasswordResetPlaceholderEmail() {
        testUser.setEmail("830123104032" + StudentIdentity.PLACEHOLDER_EMAIL_DOMAIN);
        when(userRepository.findByEmailAndIsDeletedFalse(testUser.getEmail()))
                .thenReturn(Optional.of(testUser));

        String result = passwordResetService.requestPasswordReset(testUser.getEmail());

        assertThat(result).isEqualTo(PasswordResetService.GENERIC_FORGOT_PASSWORD_RESPONSE);
        verify(emailJsMailer, never()).send(any(), any(), any(), any());
    }

    @Test
    @DisplayName("resetPassword successfully updates password and invalidates tokens")
    void testResetPasswordSuccess() {
        String tokenHash = PasswordResetService.hashToken("raw-token-abc");
        PasswordResetToken token = PasswordResetToken.builder()
                .id(1L)
                .user(testUser)
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .used(false)
                .build();

        when(passwordResetTokenRepository.findByTokenHash(tokenHash))
                .thenReturn(Optional.of(token));
        when(passwordEncoder.encode("NewSecure123")).thenReturn("newHashedPassword");

        passwordResetService.resetPassword("raw-token-abc", "NewSecure123");

        assertThat(testUser.getPasswordHash()).isEqualTo("newHashedPassword");
        assertThat(testUser.getMustChangePassword()).isFalse();
        assertThat(token.getUsed()).isTrue();

        verify(userRepository).save(testUser);
        verify(passwordResetTokenRepository).save(token);
        verify(passwordResetTokenRepository).invalidateAllForUser(100L);
        verify(userDetailsService).evict("student@gces.edu");
        verify(tokenProvider).evictUser(100L, "student@gces.edu");
    }

    @Test
    @DisplayName("resetPassword throws BadRequestException when token is expired")
    void testResetPasswordExpiredToken() {
        String tokenHash = PasswordResetService.hashToken("expired-token");
        PasswordResetToken token = PasswordResetToken.builder()
                .id(1L)
                .user(testUser)
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now().minusMinutes(5))
                .used(false)
                .build();

        when(passwordResetTokenRepository.findByTokenHash(tokenHash))
                .thenReturn(Optional.of(token));

        assertThatThrownBy(() -> passwordResetService.resetPassword("expired-token", "NewSecure123"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid or expired");
    }

    @Test
    @DisplayName("resetPassword throws BadRequestException when token is already used")
    void testResetPasswordUsedToken() {
        String tokenHash = PasswordResetService.hashToken("used-token");
        PasswordResetToken token = PasswordResetToken.builder()
                .id(1L)
                .user(testUser)
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .used(true)
                .build();

        when(passwordResetTokenRepository.findByTokenHash(tokenHash))
                .thenReturn(Optional.of(token));

        assertThatThrownBy(() -> passwordResetService.resetPassword("used-token", "NewSecure123"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid or expired");
    }

    @Test
    @DisplayName("resetPassword validates password requirements")
    void testResetPasswordValidatesPasswordPolicy() {
        String tokenHash = PasswordResetService.hashToken("token-123");
        PasswordResetToken token = PasswordResetToken.builder()
                .id(1L)
                .user(testUser)
                .tokenHash(tokenHash)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .used(false)
                .build();

        when(passwordResetTokenRepository.findByTokenHash(tokenHash))
                .thenReturn(Optional.of(token));

        // Too short (< 8)
        assertThatThrownBy(() -> passwordResetService.resetPassword("token-123", "Short1"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("at least 8 characters");

        // No uppercase
        assertThatThrownBy(() -> passwordResetService.resetPassword("token-123", "nouppercase123"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("uppercase");

        // No lowercase
        assertThatThrownBy(() -> passwordResetService.resetPassword("token-123", "NOLOWERCASE123"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("lowercase");

        // No digit
        assertThatThrownBy(() -> passwordResetService.resetPassword("token-123", "NoDigitHere!"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("digit");
    }

    @Test
    @DisplayName("adminInitiatePasswordReset sends email for user with valid email")
    void testAdminInitiatePasswordResetSuccess() {
        when(userRepository.findByIdAndIsDeletedFalse(100L))
                .thenReturn(Optional.of(testUser));
        when(emailJsMailer.isConfigured()).thenReturn(true);
        doNothing().when(emailJsMailer).send(anyString(), anyString(), anyString(), anyString());

        passwordResetService.adminInitiatePasswordReset(100L);

        verify(passwordResetTokenRepository).invalidateAllForUser(100L);
        verify(passwordResetTokenRepository).save(any(PasswordResetToken.class));
        verify(emailJsMailer).send(eq("student@gces.edu"), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("adminInitiatePasswordReset throws BadRequestException if user has placeholder email")
    void testAdminInitiatePasswordResetPlaceholderEmail() {
        testUser.setEmail("830123104032" + StudentIdentity.PLACEHOLDER_EMAIL_DOMAIN);
        when(userRepository.findByIdAndIsDeletedFalse(100L))
                .thenReturn(Optional.of(testUser));

        assertThatThrownBy(() -> passwordResetService.adminInitiatePasswordReset(100L))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("no registered email address");
    }

    @Test
    @DisplayName("adminInitiatePasswordResetForStudent sends email using student profile email")
    void testAdminInitiatePasswordResetForStudentSuccess() {
        StudentProfile profile = StudentProfile.builder()
                .id(50L)
                .user(testUser)
                .email("student.real@gces.edu")
                .fullName("Bhavya Student")
                .build();

        when(studentProfileRepository.findById(50L))
                .thenReturn(Optional.of(profile));
        when(emailJsMailer.isConfigured()).thenReturn(true);
        doNothing().when(emailJsMailer).send(anyString(), anyString(), anyString(), anyString());

        passwordResetService.adminInitiatePasswordResetForStudent(50L);

        verify(emailJsMailer).send(eq("student.real@gces.edu"), eq("Bhavya Student"), anyString(), anyString());
    }
}
