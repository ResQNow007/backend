
package com.resqnow.auth.mapper;

import com.resqnow.auth.dto.response.user.*;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.entity.Role;
import com.resqnow.auth.entity.Permission;

import java.util.Set;
import java.util.stream.Collectors;

public class UserMapper {

    private UserMapper() {
    }

    public static UserPrivateDto toPrivateDto(User user) {

        return new UserPrivateDto(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getPhoneNumber(),
            user.getAccountStatus(),
            user.getAuthProvider(),
            mapRoles(user.getRoles()),
            mapPermissions(user.getRoles()),
            user.getCreatedAt(),
            user.getUpdatedAt()
        );
    }

    public static UserPublicDto toPublicDto(User user) {

        return new UserPublicDto(
            user.getId(),
            user.getFullName()
        );
    }

    public static UserAdminDto toAdminDto(User user) {

        return new UserAdminDto(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getPhoneNumber(),
            user.getAccountStatus(),
            user.getAuthProvider(),
            mapRoles(user.getRoles()),
            user.getCreatedAt(),
            user.getUpdatedAt()
        );
    }

    private static Set<String> mapRoles(Set<Role> roles) {

        return roles.stream()
            .map(Role::getName)
            .collect(Collectors.toSet());
    }

    private static Set<String> mapPermissions(Set<Role> roles) {

        return roles.stream()
            .flatMap(role -> role.getPermissions().stream())
            .map(Permission::getName)
            .collect(Collectors.toSet());
    }
}
