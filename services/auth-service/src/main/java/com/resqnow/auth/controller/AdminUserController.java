
package com.resqnow.auth.controller;

import com.resqnow.auth.dto.request.admin.SuspendUserRequest;
import com.resqnow.auth.service.AccountManagementService;
import com.resqnow.auth.service.RoleService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AccountManagementService accountManagementService;
    private final RoleService roleService;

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
