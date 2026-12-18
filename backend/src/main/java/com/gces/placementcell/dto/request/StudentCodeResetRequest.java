package com.gces.placementcell.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Student "forgot password", step 2: the emailed code and the new password. Same password rules as a change. */
public record StudentCodeResetRequest(

        @NotBlank(message = "Enter your register number")
        @Size(max = 30, message = "That is too long to be a register number")
        String registerNumber,

        @NotBlank(message = "Enter the 6-digit code from the email")
        @Pattern(regexp = "^\\s*\\d{6}\\s*$", message = "The code is 6 digits")
        String code,

        @NotBlank(message = "New password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$",
                message = "Password must contain an uppercase letter, a lowercase letter and a digit"
        )
        String newPassword
) {
}
