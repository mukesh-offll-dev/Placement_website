package com.gces.placementcell.controller;

import com.gces.placementcell.dto.request.ChangeEmailRequest;
import com.gces.placementcell.dto.request.ChangeDisplayNameRequest;
import com.gces.placementcell.dto.request.ChangeRecoveryEmailRequest;
import com.gces.placementcell.dto.response.AdminAccountDto;
import com.gces.placementcell.service.AdminAccountService;
import org.springframework.web.bind.annotation.GetMapping;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.dto.response.AuthResponse;
import com.gces.placementcell.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in admin's own account settings. The password is changed through
 * POST /auth/change-password, which every signed-in user shares.
 */
@RestController
@RequestMapping("/admin/account")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminAccountController {

    private final AuthService authService;
    private final AdminAccountService adminAccountService;

    /** Sign-in email and the registered recovery email. */
    @GetMapping
    public ResponseEntity<ApiResponse<AdminAccountDto>> account(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ApiResponse.success(adminAccountService.get(userDetails.getUsername())));
    }

    /** Changes the display name shown beside the avatar and in greetings. */
    @PutMapping("/name")
    public ResponseEntity<ApiResponse<AdminAccountDto>> name(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangeDisplayNameRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Name updated",
                adminAccountService.setName(userDetails.getUsername(), request)));
    }

    /** Sets (or, when blank, removes) the recovery email; the current password is required. */
    @PutMapping("/recovery-email")
    public ResponseEntity<ApiResponse<AdminAccountDto>> recoveryEmail(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangeRecoveryEmailRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Recovery email updated",
                adminAccountService.setRecoveryEmail(userDetails.getUsername(), request)));
    }

    /** Changes the sign-in email (current password required) and returns a fresh token for the new email. */
    @PutMapping("/email")
    public ResponseEntity<ApiResponse<AuthResponse>> changeEmail(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangeEmailRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Email updated", authService.changeEmail(userDetails.getUsername(), request)));
    }
}
