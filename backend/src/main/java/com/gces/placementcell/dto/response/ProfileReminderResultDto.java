package com.gces.placementcell.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfileReminderResultDto {
    private int remindedCount;
    private int notificationsCreated;
    private int emailsSent;
    private int emailsFailed;
    private int skippedCount;
    private String message;
}
