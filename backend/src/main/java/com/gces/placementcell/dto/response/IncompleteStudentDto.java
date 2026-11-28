package com.gces.placementcell.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IncompleteStudentDto {
    private Long studentId;
    private Long userId;
    private String fullName;
    private String rollNo;
    private String email;
    private String phone;
    private String department;
    private String batch;
    private int profileCompletionPercent;
    private List<String> missingFields;
    private LocalDateTime lastReminderSentAt;
}
