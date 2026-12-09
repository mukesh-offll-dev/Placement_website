package com.gces.placementcell.dto.recruitment;

import java.util.List;

/** What a bulk action did: applications changed, and those left as they were with the reason. */
public record RecruitmentActionResult(List<Long> updated, List<Skipped> skipped, int notified) {

    public record Skipped(Long applicationId, String studentName, String reason) {
    }
}
