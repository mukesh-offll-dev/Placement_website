package com.gces.placementcell.service;

import com.gces.placementcell.dto.request.LoginRequest;
import com.gces.placementcell.dto.request.RegisterRequest;
import com.gces.placementcell.dto.response.AuthResponse;
import com.gces.placementcell.dto.response.UserResponse;

/**
 * Registration, login and current-user lookup for students and staff.
 */
public interface AuthService {

    /** Staff only. Students have no self-registration: the placement cell creates their accounts. */
    AuthResponse registerAdmin(RegisterRequest request);

    AuthResponse login(LoginRequest request);

    UserResponse getCurrentUser(String email);

    /** Replaces the signed-in user's password and clears the forced-change flag; returns a fresh token. */
    AuthResponse changePassword(String email, com.gces.placementcell.dto.request.ChangePasswordRequest request);

    /** Replaces the signed-in user's sign-in email after re-checking their password; returns a fresh token. */
    AuthResponse changeEmail(String currentEmail, com.gces.placementcell.dto.request.ChangeEmailRequest request);
}
