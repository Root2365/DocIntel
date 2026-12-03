package com.docintel.backend.dto;

import java.time.LocalDateTime;

import com.docintel.backend.entity.Role;

public record AdminUserResponse(
        Long id,
        String name,
        String email,
        Role role,
        LocalDateTime createdAt,
        boolean protectedAdmin
) {
}
