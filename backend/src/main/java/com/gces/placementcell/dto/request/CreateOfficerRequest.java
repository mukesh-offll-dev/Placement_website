package com.gces.placementcell.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * POST /admin/officers. The admin may choose the officer's first password; when it is left blank a
 * temporary one is generated. Either way the officer must change it at first sign-in.
 */
public record CreateOfficerRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 120, message = "Full name cannot exceed 120 characters")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid address")
        @Size(max = 150, message = "Email cannot exceed 150 characters")
        String email,

        @Size(max = 60, message = "Designation cannot exceed 60 characters")
        String designation,

        @Pattern(
                regexp = "^$|^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,72}$",
                message = "Password must be 8-72 characters with an uppercase letter, a lowercase letter and a digit"
        )
        String password
) {
}
