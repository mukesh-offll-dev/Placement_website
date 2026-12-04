package com.gces.placementcell.controller;

import com.gces.placementcell.dto.request.SendNotificationRequest;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.service.CustomNotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admins and placement officers write a notification and send it to students. */
@RestController
@RequestMapping("/admin/notifications")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'PLACEMENT_OFFICER')")
public class AdminNotificationController {

    private final CustomNotificationService customNotificationService;

    /** How many students the notification would reach (and a few names). Sends nothing; title and message may still be empty. */
    @PostMapping("/send/preview")
    public ResponseEntity<ApiResponse<CustomNotificationService.Preview>> preview(
            @RequestBody SendNotificationRequest request) {
        return ResponseEntity.ok(ApiResponse.success(customNotificationService.preview(request)));
    }

    /** Sends it in-app to every matching student, and by email when asked. */
    @PostMapping("/send")
    public ResponseEntity<ApiResponse<CustomNotificationService.Result>> send(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody SendNotificationRequest request) {
        CustomNotificationService.Result result = customNotificationService.send(userDetails.getUsername(), request);
        return ResponseEntity.ok(ApiResponse.success("Notification sent to " + result.recipients() + " student(s)", result));
    }
}
