package com.gces.placementcell.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gces.placementcell.dto.request.SendProfileReminderRequest;
import com.gces.placementcell.dto.response.IncompleteStudentDto;
import com.gces.placementcell.dto.response.ProfileReminderResultDto;
import com.gces.placementcell.dto.response.ProfileReminderStatsDto;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.security.TokenProvider;
import com.gces.placementcell.service.ProfileReminderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Profile Reminder Controller Tests")
class ProfileReminderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TokenProvider tokenProvider;

    @MockBean
    private ProfileReminderService profileReminderService;

    @MockBean
    private UserRepository userRepository;

    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setUp() {
        User adminUser = User.builder()
                .id(1L)
                .email("admin@gces.edu")
                .role(UserRole.ADMIN)
                .isActive(true)
                .isDeleted(false)
                .build();

        User studentUser = User.builder()
                .id(2L)
                .email("student@gces.edu")
                .role(UserRole.STUDENT)
                .isActive(true)
                .isDeleted(false)
                .build();

        when(userRepository.findByIdAndIsDeletedFalse(1L)).thenReturn(Optional.of(adminUser));
        when(userRepository.findByEmailAndIsDeletedFalse("admin@gces.edu")).thenReturn(Optional.of(adminUser));
        when(userRepository.findByIdAndIsDeletedFalse(2L)).thenReturn(Optional.of(studentUser));
        when(userRepository.findByEmailAndIsDeletedFalse("student@gces.edu")).thenReturn(Optional.of(studentUser));

        adminToken = "Bearer " + tokenProvider.generateToken(adminUser);
        studentToken = "Bearer " + tokenProvider.generateToken(studentUser);
    }

    @Test
    @DisplayName("GET /admin/profile-reminders/statistics returns stats for admin")
    void getStatisticsSuccess() throws Exception {
        ProfileReminderStatsDto stats = ProfileReminderStatsDto.builder()
                .totalStudents(50)
                .completedProfiles(35)
                .incompleteProfiles(15)
                .completionRate(70.0)
                .build();

        when(profileReminderService.getProfileReminderStats()).thenReturn(stats);

        mockMvc.perform(get("/admin/profile-reminders/statistics")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalStudents").value(50))
                .andExpect(jsonPath("$.data.completedProfiles").value(35))
                .andExpect(jsonPath("$.data.incompleteProfiles").value(15))
                .andExpect(jsonPath("$.data.completionRate").value(70.0));
    }

    @Test
    @DisplayName("GET /admin/profile-reminders/incomplete-students returns student list for admin")
    void getIncompleteStudentsSuccess() throws Exception {
        IncompleteStudentDto student = IncompleteStudentDto.builder()
                .studentId(101L)
                .userId(11L)
                .fullName("John Doe")
                .rollNo("830123104001")
                .email("john@example.com")
                .department("Computer Science (CSE)")
                .batch("2022-2026")
                .profileCompletionPercent(71)
                .missingFields(List.of("CGPA", "resume"))
                .build();

        when(profileReminderService.getIncompleteStudents()).thenReturn(List.of(student));

        mockMvc.perform(get("/admin/profile-reminders/incomplete-students")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].studentId").value(101))
                .andExpect(jsonPath("$.data[0].fullName").value("John Doe"))
                .andExpect(jsonPath("$.data[0].rollNo").value("830123104001"))
                .andExpect(jsonPath("$.data[0].missingFields[0]").value("CGPA"))
                .andExpect(jsonPath("$.data[0].missingFields[1]").value("resume"));
    }

    @Test
    @DisplayName("POST /admin/profile-reminders/send triggers reminders and returns summary")
    void sendRemindersSuccess() throws Exception {
        ProfileReminderResultDto result = ProfileReminderResultDto.builder()
                .remindedCount(5)
                .notificationsCreated(5)
                .emailsSent(4)
                .emailsFailed(0)
                .skippedCount(2)
                .message("Sent reminders to 5 student(s).")
                .build();

        when(profileReminderService.sendManualReminders(any())).thenReturn(result);

        SendProfileReminderRequest request = new SendProfileReminderRequest(List.of(101L, 102L));

        mockMvc.perform(post("/admin/profile-reminders/send")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.remindedCount").value(5))
                .andExpect(jsonPath("$.data.notificationsCreated").value(5))
                .andExpect(jsonPath("$.data.emailsSent").value(4))
                .andExpect(jsonPath("$.data.emailsFailed").value(0))
                .andExpect(jsonPath("$.data.skippedCount").value(2));
    }

    @Test
    @DisplayName("Admin profile reminder endpoints reject unauthorized or non-admin requests")
    void profileRemindersAccessDeniedForStudents() throws Exception {
        mockMvc.perform(get("/admin/profile-reminders/statistics")
                        .header(HttpHeaders.AUTHORIZATION, studentToken)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/profile-reminders/statistics")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }
}
