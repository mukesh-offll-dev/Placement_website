package com.gces.placementcell.controller;

import com.gces.placementcell.dto.request.SendProfileReminderRequest;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.dto.response.IncompleteStudentDto;
import com.gces.placementcell.dto.response.ProfileReminderResultDto;
import com.gces.placementcell.dto.response.ProfileReminderStatsDto;
import com.gces.placementcell.service.ProfileReminderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller for managing incomplete student profile reminders.
 * Secured for ADMIN and PLACEMENT_OFFICER roles.
 */
@RestController
@RequestMapping({"/admin/profile-reminders", "/api/admin/profile-reminders"})
@RequiredArgsConstructor
public class ProfileReminderController {

    private final ProfileReminderService profileReminderService;

    /**
     * GET /api/admin/profile-reminders/statistics
     * Retrieve total, completed, incomplete profiles counts and completion rate.
     */
    @GetMapping("/statistics")
    public ResponseEntity<ApiResponse<ProfileReminderStatsDto>> getStatistics() {
        ProfileReminderStatsDto stats = profileReminderService.getProfileReminderStats();
        return ResponseEntity.ok(ApiResponse.success("Profile reminder statistics retrieved successfully", stats));
    }

    /**
     * GET /api/admin/profile-reminders/incomplete-students
     * Retrieve list of active students who have incomplete profiles.
     */
    @GetMapping("/incomplete-students")
    public ResponseEntity<ApiResponse<List<IncompleteStudentDto>>> getIncompleteStudents() {
        List<IncompleteStudentDto> students = profileReminderService.getIncompleteStudents();
        return ResponseEntity.ok(ApiResponse.success("Incomplete students retrieved successfully", students));
    }

    /**
     * POST /api/admin/profile-reminders/send
     * Trigger in-app notifications and email reminders to students with incomplete profiles.
     */
    @PostMapping("/send")
    public ResponseEntity<ApiResponse<ProfileReminderResultDto>> sendReminders(
            @RequestBody(required = false) SendProfileReminderRequest request) {
        List<Long> studentIds = request != null ? request.getStudentIds() : null;
        ProfileReminderResultDto result = profileReminderService.sendManualReminders(studentIds);
        return ResponseEntity.ok(ApiResponse.success(result.getMessage(), result));
    }
}
