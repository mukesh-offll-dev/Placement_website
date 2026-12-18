package com.gces.placementcell.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Student "forgot password", step 1: email a 6-digit code to the address on this register number. */
public record StudentResetCodeRequest(

        @NotBlank(message = "Enter your register number")
        @Size(max = 30, message = "That is too long to be a register number")
        String registerNumber
) {
}
