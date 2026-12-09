package com.gces.placementcell.dto.recruitment;

import com.gces.placementcell.entity.enums.DriveMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** A selection round to add or edit. position (1-based) places a new round; omitted = last. */
public record RoundRequest(
        @NotBlank(message = "Round name is required")
        @Size(max = 120, message = "Round name cannot exceed 120 characters") String roundName,
        DriveMode roundMode,
        LocalDate scheduledOn,
        @Size(max = 500, message = "Description cannot exceed 500 characters") String description,
        Integer position) {
}
