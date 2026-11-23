package com.resqnow.auth.mapper;

import com.resqnow.auth.dto.response.permission.PermissionDto;
import com.resqnow.auth.entity.Permission;

public class PermissionMapper {

    private PermissionMapper() {
    }

    public static PermissionDto toDto(Permission permission) {

        return new PermissionDto(
            permission.getId(),
            permission.getName(),
            permission.getDescription()
        );
    }
}