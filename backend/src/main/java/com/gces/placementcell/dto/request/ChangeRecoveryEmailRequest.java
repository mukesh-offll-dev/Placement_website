package com.gces.placementcell.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PUT /admin/account/recovery-email. A blank recovery email removes it. */
public record ChangeRecoveryEmailRequest(
        @NotBlank(message = "Current password is required")
        @Size(max = 100, message = "Password cannot exceed 100 characters")
        String currentPassword,

        @Email(message = "Email must be a valid address")
        @Size(max = 150, message = "Email cannot exceed 150 characters")
        String recoveryEmail
) {
}
