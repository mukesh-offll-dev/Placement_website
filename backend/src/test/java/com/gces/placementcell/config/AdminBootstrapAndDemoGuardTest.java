package com.gces.placementcell.config;

import com.gces.placementcell.entity.AdminProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.AdminProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.service.PasswordResetService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("First-admin bootstrap and the demo-data guard")
class AdminBootstrapAndDemoGuardTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final AdminProfileRepository adminProfileRepository = mock(AdminProfileRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final PasswordResetService resetService = mock(PasswordResetService.class);

    private AdminDataInitializer initializer(String email, String password) {
        AdminDataInitializer init = new AdminDataInitializer(userRepository, adminProfileRepository, encoder, resetService);
        ReflectionTestUtils.setField(init, "defaultEmail", email);
        ReflectionTestUtils.setField(init, "defaultPassword", password);
        ReflectionTestUtils.setField(init, "defaultName", "Administrator");
        when(userRepository.countByRoleAndIsDeletedFalse(UserRole.ADMIN)).thenReturn(0L);
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        when(adminProfileRepository.save(any(AdminProfile.class))).thenAnswer(i -> i.getArgument(0));
        return init;
    }

    @Test
    @DisplayName("Without DEFAULT_ADMIN_PASSWORD the admin is created with an unusable password and a setup link is emailed")
    void bootstrapWithoutPassword() {
        initializer("Owner@Example.com", "").run();

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        User admin = saved.getValue();
        assertEquals("owner@example.com", admin.getEmail());
        assertEquals(UserRole.ADMIN, admin.getRole());
        assertTrue(admin.getMustChangePassword());
        // Nothing that anyone could type matches the stored hash.
        for (String guess : new String[]{"Admin@1234", "admin", "password", "", "Administrator"}) {
            assertFalse(encoder.matches(guess, admin.getPasswordHash()), guess);
        }
        verify(resetService).requestReset("owner@example.com");
    }

    @Test
    @DisplayName("With an operator-chosen password it is used (hashed) and no link is needed")
    void bootstrapWithPassword() {
        initializer("owner@example.com", "Chosen@Pass1").run();

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertTrue(encoder.matches("Chosen@Pass1", saved.getValue().getPasswordHash()));
        verify(resetService, never()).requestReset(anyString());
    }

    @Test
    @DisplayName("No address configured: nothing is created, and nothing falls back to a built-in account")
    void bootstrapWithoutEmail() {
        initializer("", "").run();
        verify(userRepository, never()).save(any(User.class));
        verify(resetService, never()).requestReset(anyString());
    }

    @Test
    @DisplayName("An existing admin is never touched")
    void bootstrapSkippedWhenAdminExists() {
        AdminDataInitializer init = initializer("owner@example.com", "");
        when(userRepository.countByRoleAndIsDeletedFalse(UserRole.ADMIN)).thenReturn(1L);
        init.run();
        verify(userRepository, never()).save(any(User.class));
    }

    private static DemoDataGuard guard(String url, boolean allowExternal, String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return new DemoDataGuard(env, url, allowExternal);
    }

    @Test
    @DisplayName("Demo data is refused under a production profile, even on H2 and even with every switch on")
    void guardRefusesProduction() {
        assertFalse(guard("jdbc:h2:mem:x", true, "prod").allowed("t"));
        assertFalse(guard("jdbc:h2:mem:x", true, "production").allowed("t"));
        assertFalse(guard("jdbc:postgresql://db.example.com/neondb", true, "prod").allowed("t"));
        assertFalse(guard("jdbc:postgresql://db.example.com/neondb", true, "dev", "prod").allowed("t"));
    }

    @Test
    @DisplayName("Outside production it is allowed on local H2, and on another database only by explicit opt-in")
    void guardAllowsLocalOnly() {
        assertTrue(guard("jdbc:h2:mem:x", false, "dev").allowed("t"));
        assertTrue(guard("jdbc:h2:file:./data/db", false).allowed("t"));
        assertFalse(guard("jdbc:postgresql://db.example.com/neondb", false, "dev").allowed("t"));
        assertFalse(guard("jdbc:postgresql://db.example.com/neondb", false).allowed("t"));
        assertTrue(guard("jdbc:postgresql://localhost/throwaway", true, "dev").allowed("t"));
    }
}
