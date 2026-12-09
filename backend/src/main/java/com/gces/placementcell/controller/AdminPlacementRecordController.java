package com.gces.placementcell.controller;

import com.gces.placementcell.dto.recruitment.PlacementRecordRequest;
import com.gces.placementcell.dto.recruitment.PlacementRecordResponse;
import com.gces.placementcell.dto.recruitment.RevokeRequest;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.entity.enums.PlacementRecordStatus;
import com.gces.placementcell.service.PlacementAnalyticsService;
import com.gces.placementcell.service.PlacementRecordService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Permanent placement records and analytics. Admins and placement officers read, add and edit;
 * revoking and restoring is admin-only. There is no delete.
 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminPlacementRecordController {

    private final PlacementRecordService recordService;
    private final PlacementAnalyticsService analyticsService;

    @GetMapping("/placement-records")
    public ResponseEntity<ApiResponse<Page<PlacementRecordResponse>>> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String academicYear,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) PlacementRecordStatus status,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String batch,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                recordService.search(search, academicYear, department, status, company, batch, page, size)));
    }

    @GetMapping("/placement-records/filters")
    public ResponseEntity<ApiResponse<Map<String, List<String>>>> filters() {
        return ResponseEntity.ok(ApiResponse.success(recordService.filters()));
    }

    @GetMapping("/placement-records/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String academicYear,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) PlacementRecordStatus status,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String batch) {
        return CsvResponses.attachment(
                recordService.exportCsv(search, academicYear, department, status, company, batch),
                "placement_records");
    }

    @GetMapping("/placement-records/{id}")
    public ResponseEntity<ApiResponse<PlacementRecordResponse>> get(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(recordService.get(id)));
    }

    @PostMapping("/placement-records")
    public ResponseEntity<ApiResponse<PlacementRecordResponse>> create(
            @AuthenticationPrincipal UserDetails user, @Valid @RequestBody PlacementRecordRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Placement record added",
                recordService.create(user.getUsername(), request)));
    }

    @PutMapping("/placement-records/{id}")
    public ResponseEntity<ApiResponse<PlacementRecordResponse>> update(
            @AuthenticationPrincipal UserDetails user, @PathVariable Long id,
            @Valid @RequestBody PlacementRecordRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Placement record updated",
                recordService.update(user.getUsername(), id, request)));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/placement-records/{id}/revoke")
    public ResponseEntity<ApiResponse<PlacementRecordResponse>> revoke(
            @AuthenticationPrincipal UserDetails user, @PathVariable Long id,
            @Valid @RequestBody RevokeRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Placement record revoked",
                recordService.revoke(user.getUsername(), id, request.reason())));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/placement-records/{id}/restore")
    public ResponseEntity<ApiResponse<PlacementRecordResponse>> restore(
            @AuthenticationPrincipal UserDetails user, @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Placement record restored",
                recordService.restore(user.getUsername(), id)));
    }

    @GetMapping("/placement-analytics")
    public ResponseEntity<ApiResponse<PlacementAnalyticsService.Analytics>> analytics(
            @RequestParam(required = false) String academicYear,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String batch) {
        return ResponseEntity.ok(ApiResponse.success(analyticsService.analytics(academicYear, department, batch)));
    }
}
