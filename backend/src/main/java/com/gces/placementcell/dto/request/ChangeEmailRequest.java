package com.gces.placementcell.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PUT /admin/account/email: the signed-in admin changing their own sign-in email. */
public record ChangeEmailRequest(
        @NotBlank(message = "Current password is required")
        @Size(max = 100, message = "Password cannot exceed 100 characters")
        String currentPassword,

        @NotBlank(message = "New email is required")
        @Email(message = "Email must be a valid address")
        @Size(max = 150, message = "Email cannot exceed 150 characters")
        String newEmail
) {
}
