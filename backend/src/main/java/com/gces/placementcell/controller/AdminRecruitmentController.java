package com.gces.placementcell.controller;

import com.gces.placementcell.dto.recruitment.RecruitmentActionRequest;
import com.gces.placementcell.dto.recruitment.RecruitmentActionResult;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.JobCard;
import com.gces.placementcell.dto.recruitment.RecruitmentViews.Pipeline;
import com.gces.placementcell.dto.recruitment.RoundOrderRequest;
import com.gces.placementcell.dto.recruitment.RoundRequest;
import com.gces.placementcell.dto.response.ApiResponse;
import com.gces.placementcell.service.RecruitmentService;
import com.gces.placementcell.service.RecruitmentService.BoardView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Job-based recruitment workspace for admins and placement officers (/admin/** is staff-only). */
@RestController
@RequestMapping("/admin/recruitment")
@RequiredArgsConstructor
public class AdminRecruitmentController {

    private final RecruitmentService recruitmentService;

    @GetMapping("/jobs")
    public ResponseEntity<ApiResponse<List<JobCard>>> board(
            @RequestParam(defaultValue = "CURRENT") BoardView view,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String academicYear) {
        return ResponseEntity.ok(ApiResponse.success(recruitmentService.board(view, search, academicYear)));
    }

    @GetMapping("/academic-years")
    public ResponseEntity<ApiResponse<List<String>>> academicYears() {
        return ResponseEntity.ok(ApiResponse.success(recruitmentService.academicYears()));
    }

    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<ApiResponse<Pipeline>> pipeline(@PathVariable Long jobId) {
        return ResponseEntity.ok(ApiResponse.success(recruitmentService.pipeline(jobId)));
    }

    @PostMapping("/jobs/{jobId}/rounds")
    public ResponseEntity<ApiResponse<Pipeline>> addRound(@PathVariable Long jobId,
                                                          @Valid @RequestBody RoundRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Round added", recruitmentService.addRound(jobId, request)));
    }

    @PutMapping("/jobs/{jobId}/rounds/order")
    public ResponseEntity<ApiResponse<Pipeline>> reorderRounds(@PathVariable Long jobId,
                                                               @Valid @RequestBody RoundOrderRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Rounds reordered",
                recruitmentService.reorderRounds(jobId, request.roundIds())));
    }

    @PutMapping("/jobs/{jobId}/rounds/{roundId}")
    public ResponseEntity<ApiResponse<Pipeline>> updateRound(@PathVariable Long jobId, @PathVariable Long roundId,
                                                             @Valid @RequestBody RoundRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Round updated",
                recruitmentService.updateRound(jobId, roundId, request)));
    }

    @DeleteMapping("/jobs/{jobId}/rounds/{roundId}")
    public ResponseEntity<ApiResponse<Pipeline>> deleteRound(@PathVariable Long jobId, @PathVariable Long roundId) {
        return ResponseEntity.ok(ApiResponse.success("Round removed", recruitmentService.deleteRound(jobId, roundId)));
    }

    @PostMapping("/jobs/{jobId}/actions")
    public ResponseEntity<ApiResponse<RecruitmentActionResult>> act(
            @AuthenticationPrincipal UserDetails user, @PathVariable Long jobId,
            @Valid @RequestBody RecruitmentActionRequest request) {
        RecruitmentActionResult result = recruitmentService.act(user.getUsername(), jobId, request);
        String message = result.updated().size() + " updated"
                + (result.skipped().isEmpty() ? "" : ", " + result.skipped().size() + " skipped");
        return ResponseEntity.ok(ApiResponse.success(message, result));
    }

    @PostMapping("/jobs/{jobId}/archive")
    public ResponseEntity<ApiResponse<JobCard>> archive(@PathVariable Long jobId) {
        return ResponseEntity.ok(ApiResponse.success("Job archived", recruitmentService.setArchived(jobId, true)));
    }

    @PostMapping("/jobs/{jobId}/unarchive")
    public ResponseEntity<ApiResponse<JobCard>> unarchive(@PathVariable Long jobId) {
        return ResponseEntity.ok(ApiResponse.success("Job restored to current", recruitmentService.setArchived(jobId, false)));
    }

    @GetMapping("/jobs/{jobId}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long jobId) {
        return CsvResponses.attachment(recruitmentService.exportCsv(jobId), "job_" + jobId + "_applicants");
    }
}
