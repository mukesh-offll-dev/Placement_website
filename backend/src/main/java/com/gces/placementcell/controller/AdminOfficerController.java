package com.gces.placementcell.controller;

import com.gces.placementcell.dto.request.CreateOfficerRequest;
import com.gces.placementcell.dto.request.UpdateOfficerRequest;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.dto.response.OfficerCredentialsResponse;
import com.gces.placementcell.dto.response.OfficerDto;
import com.gces.placementcell.service.PlacementOfficerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Placement officer accounts. ADMIN only (placement officers get 403). */
@RestController
@RequestMapping("/admin/officers")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminOfficerController {

    private final PlacementOfficerService officerService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<OfficerDto>>> list() {
        return ResponseEntity.ok(ApiResponse.success(officerService.list()));
    }

    /** A generated temporary password is in this response only; it is never shown again. */
    @PostMapping
    public ResponseEntity<ApiResponse<OfficerCredentialsResponse>> create(@Valid @RequestBody CreateOfficerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Placement officer created", officerService.create(request)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<OfficerDto>> update(@PathVariable Long id, @Valid @RequestBody UpdateOfficerRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Placement officer updated", officerService.update(id, request)));
    }

    @PatchMapping("/{id}/disable")
    public ResponseEntity<ApiResponse<OfficerDto>> disable(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Placement officer deactivated", officerService.setEnabled(id, false)));
    }

    @PatchMapping("/{id}/enable")
    public ResponseEntity<ApiResponse<OfficerDto>> enable(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Placement officer activated", officerService.setEnabled(id, true)));
    }

    @PostMapping("/{id}/reset-password")
    public ResponseEntity<ApiResponse<OfficerCredentialsResponse>> resetPassword(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Temporary password issued", officerService.resetPassword(id)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        officerService.delete(id);
        return ResponseEntity.ok(ApiResponse.success("Placement officer deleted", null));
    }
}
