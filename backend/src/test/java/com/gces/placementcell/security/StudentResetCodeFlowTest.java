package com.gces.placementcell.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gces.placementcell.entity.StudentProfile;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.AccountStatus;
import com.gces.placementcell.entity.enums.PlacementStatus;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.PasswordResetTokenRepository;
import com.gces.placementcell.repository.StudentProfileRepository;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.service.PasswordResetMailer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Student forgot password: register number -> 6-digit code by email -> new password. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("Student reset with an emailed code (integration)")
class StudentResetCodeFlowTest {

    private static final String OLD_PASSWORD = "OldPassword1";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private StudentProfileRepository studentProfileRepository;
    @Autowired private PasswordResetTokenRepository tokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @MockBean private PasswordResetMailer resetMailer;

    private String registerNumber;
    private String email;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        email = "mukesh" + tag + "@example.com";
        User student = userRepository.save(User.builder()
                .email(email).passwordHash(passwordEncoder.encode(OLD_PASSWORD))
                .role(UserRole.STUDENT).accountStatus(AccountStatus.ACTIVE).isActive(true)
                .isEmailVerified(true).isDeleted(false).mustChangePassword(false).build());
        registerNumber = ("7" + Math.abs(tag.hashCode()) + "000000000000").substring(0, 12);
        studentProfileRepository.save(StudentProfile.builder().user(student).fullName("Mukesh " + tag)
                .email(email).rollNo(registerNumber).department("Computer Science")
                .departmentCode("CSE").placementStatus(PlacementStatus.ACTIVE).profileSetupCompleted(true).build());
        when(resetMailer.canSend()).thenReturn(true);
        when(resetMailer.sendResetCode(anyString(), anyString(), anyString(), anyLong())).thenReturn(true);
    }

    private ResultActions askCode(String reg) throws Exception {
        return mockMvc.perform(post("/auth/student/reset-code").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("registerNumber", reg))));
    }

    private ResultActions reset(String code, String password) throws Exception {
        return mockMvc.perform(post("/auth/student/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "registerNumber", registerNumber, "code", code, "newPassword", password))));
    }

    private String mailedCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(resetMailer).sendResetCode(eq(email), anyString(), code.capture(), anyLong());
        return code.getValue();
    }

    private ResultActions login(String password) throws Exception {
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("registerNumber", registerNumber, "password", password))));
    }

    @Test
    @DisplayName("Register number -> masked email -> code + new password -> new password signs in, code is single use")
    void fullFlow() throws Exception {
        askCode(" " + registerNumber + " ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedEmail", is("muk*****@example.com")))
                .andExpect(jsonPath("$.data.expiresInMinutes", is(10)));
        String code = mailedCode();
        assertEquals(6, code.length());
        assertNotEquals(code, tokenRepository.findAll().get(0).getTokenHash());

        reset(code, "BrandNew123").andExpect(status().isOk());
        login("BrandNew123").andExpect(status().isOk());
        login(OLD_PASSWORD).andExpect(status().isUnauthorized());

        reset(code, "Another123").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Wrong codes are counted and the code dies after five")
    void wrongCodesAreLimited() throws Exception {
        askCode(registerNumber).andExpect(status().isOk());
        String code = mailedCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        reset(wrong, "BrandNew123").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("4 tries left")));
        for (int i = 0; i < 3; i++) {
            reset(wrong, "BrandNew123").andExpect(status().isBadRequest());
        }
        reset(wrong, "BrandNew123").andExpect(jsonPath("$.message", containsString("Too many wrong codes")));
        // Even the right code no longer works.
        reset(code, "BrandNew123").andExpect(status().isBadRequest());
        login(OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Unknown register number and a student with no email get clear answers; nothing is mailed")
    void clearErrors() throws Exception {
        askCode("999999999999").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("No student account")));

        StudentProfile profile = studentProfileRepository.findByRollNo(registerNumber).orElseThrow();
        String placeholder = com.gces.placementcell.service.StudentIdentity.placeholderEmail(registerNumber);
        profile.setEmail(placeholder);
        profile.getUser().setEmail(placeholder);
        askCode(registerNumber).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("no email address")));
        verify(resetMailer, never()).sendResetCode(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("At most three codes an hour")
    void hourlyLimit() throws Exception {
        for (int i = 0; i < 3; i++) {
            askCode(registerNumber).andExpect(status().isOk());
        }
        askCode(registerNumber).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Too many codes")));
    }
}
