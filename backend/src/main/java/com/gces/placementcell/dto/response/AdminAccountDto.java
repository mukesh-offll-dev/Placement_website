package com.gces.placementcell.dto.response;

/** The signed-in admin's account settings: sign-in email and the optional recovery email. */
public record AdminAccountDto(String email, String name, String recoveryEmail) {
}
