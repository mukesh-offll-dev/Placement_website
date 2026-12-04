package com.gces.placementcell.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST/DELETE /student/devices: the mobile app's Firebase registration token. */
public record DeviceTokenRequest(
        @NotBlank(message = "Token is required")
        @Size(max = 512, message = "Token is too long")
        @Pattern(regexp = "^[A-Za-z0-9_:\\-.]+$", message = "Token format is invalid")
        String token,

        @Size(max = 20) String platform
) {
}
