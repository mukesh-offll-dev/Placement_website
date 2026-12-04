package com.gces.placementcell.controller;

import com.gces.placementcell.dto.request.DeviceTokenRequest;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.entity.User;
import com.gces.placementcell.exception.ResourceNotFoundException;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.service.PushNotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

/**
 * The student mobile app registers its push token here after sign-in and removes it on sign-out.
 * /student/** is limited to the STUDENT role by SecurityConfig.
 */
@RestController
@RequestMapping("/student/devices")
@RequiredArgsConstructor
public class StudentDeviceController {

    private final PushNotificationService pushNotificationService;
    private final UserRepository userRepository;

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> register(@AuthenticationPrincipal UserDetails userDetails,
                                                      @Valid @RequestBody DeviceTokenRequest request) {
        pushNotificationService.register(currentUser(userDetails).getId(), request.token(), request.platform());
        return ResponseEntity.ok(ApiResponse.success("Device registered", null));
    }

    /** POST rather than DELETE-with-body, which some HTTP clients drop. */
    @PostMapping("/unregister")
    public ResponseEntity<ApiResponse<Void>> unregister(@AuthenticationPrincipal UserDetails userDetails,
                                                        @Valid @RequestBody DeviceTokenRequest request) {
        pushNotificationService.unregister(currentUser(userDetails).getId(), request.token());
        return ResponseEntity.ok(ApiResponse.success("Device removed", null));
    }

    private User currentUser(UserDetails userDetails) {
        return userRepository.findByEmailAndIsDeletedFalse(userDetails.getUsername())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", userDetails.getUsername()));
    }
}
