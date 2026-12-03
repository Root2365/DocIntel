package com.docintel.backend.dto;

import com.docintel.backend.entity.Role;

import jakarta.validation.constraints.NotNull;

public record UpdateUserRoleRequest(
        @NotNull Role role
) {
}
