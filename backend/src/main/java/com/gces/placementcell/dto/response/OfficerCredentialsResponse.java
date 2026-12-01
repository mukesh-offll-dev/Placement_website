package com.gces.placementcell.dto.response;

/**
 * An officer account plus the generated temporary password. The password is present only when the
 * server generated it (account creation without a chosen password, or a reset); it is never stored in
 * plain text nor returned again. It is null when the admin chose the password themselves.
 */
public record OfficerCredentialsResponse(OfficerDto officer, String temporaryPassword) {
}
