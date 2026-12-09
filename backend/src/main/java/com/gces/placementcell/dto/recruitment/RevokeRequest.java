package com.gces.placementcell.dto.recruitment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RevokeRequest(@NotBlank(message = "A reason is required") @Size(max = 255) String reason) {
}
