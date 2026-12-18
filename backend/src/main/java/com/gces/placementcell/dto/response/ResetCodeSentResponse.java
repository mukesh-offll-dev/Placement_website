package com.gces.placementcell.dto.response;

/** Where the reset code went, partly hidden (for example "muk*****@gmail.com"), and how long it lasts. */
public record ResetCodeSentResponse(String maskedEmail, long expiresInMinutes) {
}
