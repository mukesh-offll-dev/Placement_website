package com.gces.placementcell.dto.response;

import com.gces.placementcell.entity.User;

import java.time.LocalDateTime;

/** A placement officer account as shown to admins. Never carries a password. */
public record OfficerDto(
        Long id,
        String fullName,
        String email,
        String designation,
        boolean active,
        boolean mustChangePassword,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt
) {

    public static OfficerDto of(User user, String fullName, String designation) {
        return new OfficerDto(
                user.getId(),
                fullName,
                user.getEmail(),
                designation,
                Boolean.TRUE.equals(user.getIsActive()) && !Boolean.TRUE.equals(user.getIsDeleted()),
                Boolean.TRUE.equals(user.getMustChangePassword()),
                user.getLastLoginAt(),
                user.getCreatedAt());
    }
}
