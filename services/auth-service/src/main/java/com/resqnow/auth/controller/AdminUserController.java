package com.resqnow.auth.controller;

import com.resqnow.auth.dto.request.admin.SuspendUserRequest;
import com.resqnow.auth.dto.request.admin.UpdateUserRolesRequest;
import com.resqnow.auth.dto.response.admin.AdminStatsDto;
import com.resqnow.auth.dto.response.user.UserAdminDto;
import com.resqnow.auth.service.AccountManagementService;
import com.resqnow.auth.service.RoleService;
import com.resqnow.auth.service.UserService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AccountManagementService accountManagementService;
    private final RoleService roleService;
    private final UserService userService;

    @GetMapping
    public ResponseEntity<List<UserAdminDto>> getAllUsers() {
        return ResponseEntity.ok(userService.getAllUsers());
    }

    @GetMapping("/stats")
    public ResponseEntity<AdminStatsDto> getStats() {
        return ResponseEntity.ok(userService.getAdminStats());
    }

    @PutMapping("/{userId}/roles")
    public ResponseEntity<UserAdminDto> updateUserRoles(
        @PathVariable UUID userId,
        @Valid @RequestBody UpdateUserRolesRequest request
    ) {
        UserAdminDto response = roleService.updateUserRoles(userId, request.roles());
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{userId}/suspend")
    public ResponseEntity<Void> suspendUser(
        @PathVariable UUID userId,
        @Valid @RequestBody SuspendUserRequest request
    ) {

        accountManagementService.suspendUser(
            userId,
            request.suspendedUntil(),
            request.reason()
        );

        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{userId}/ban")
    public ResponseEntity<Void> banUser(
        @PathVariable UUID userId
    ) {

        accountManagementService.banUser(userId);

        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{userId}/reactivate")
    public ResponseEntity<Void> reactivateUser(
        @PathVariable UUID userId
    ) {

        accountManagementService.reactivateUser(userId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{userId}/roles/{roleId}")
    public ResponseEntity<Void> assignRole(
        @PathVariable UUID userId,
        @PathVariable UUID roleId
    ) {

        roleService.assignRoleToUser(userId, roleId);

        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{userId}/roles/{roleId}")
    public ResponseEntity<Void> removeRole(
        @PathVariable UUID userId,
        @PathVariable UUID roleId
    ) {

        roleService.removeRoleFromUser(userId, roleId);

        return ResponseEntity.noContent().build();
    }
}
