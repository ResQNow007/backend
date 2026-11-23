package com.resqnow.auth.mapper;

import com.resqnow.auth.dto.response.role.RoleDto;
import com.resqnow.auth.entity.Role;

import java.util.stream.Collectors;

public class RoleMapper {

    private RoleMapper() {
    }

    public static RoleDto toDto(Role role) {

        return new RoleDto(
            role.getId(),
            role.getName(),
            role.getDescription(),
            role.getPermissions().stream()
                .map(permission -> permission.getName())
                .collect(Collectors.toSet())
        );
    }
}