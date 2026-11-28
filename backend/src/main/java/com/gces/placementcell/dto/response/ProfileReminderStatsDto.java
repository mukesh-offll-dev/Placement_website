package com.gces.placementcell.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfileReminderStatsDto {
    private long totalStudents;
    private long completedProfiles;
    private long incompleteProfiles;
    private double completionRate;
}
