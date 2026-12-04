
package com.resqnow.auth.controller;

import com.resqnow.auth.dto.request.admin.CreatePermissionRequest;
import com.resqnow.auth.dto.request.admin.UpdatePermissionRequest;
import com.resqnow.auth.dto.response.permission.PermissionDto;

import com.resqnow.auth.service.PermissionService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/permissions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class PermissionController {

    private final PermissionService permissionService;

    @PostMapping
    public ResponseEntity<PermissionDto> createPermission(
        @Valid @RequestBody CreatePermissionRequest request
    ) {

        PermissionDto response = permissionService.createPermission(
            request.name(),
            request.description()
        );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    @GetMapping
    public ResponseEntity<List<PermissionDto>> getAllPermissions() {

        return ResponseEntity.ok(
            permissionService.getAllPermissions()
        );
    }

    @GetMapping("/{permissionId}")
    public ResponseEntity<PermissionDto> getPermissionById(
        @PathVariable UUID permissionId
    ) {

        return ResponseEntity.ok(
            permissionService.getPermissionById(permissionId)
        );
    }

    @PutMapping("/{permissionId}")
    public ResponseEntity<PermissionDto> updatePermission(
        @PathVariable UUID permissionId,
        @Valid @RequestBody UpdatePermissionRequest request
    ) {

        return ResponseEntity.ok(
            permissionService.updatePermission(
                permissionId,
                request.name(),
                request.description()
            )
        );
    }

    @DeleteMapping("/{permissionId}")
    public ResponseEntity<Void> deletePermission(
        @PathVariable UUID permissionId
    ) {

        permissionService.deletePermission(permissionId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{permissionId}/roles/{roleId}")
    public ResponseEntity<Void> assignPermissionToRole(
        @PathVariable UUID permissionId,
        @PathVariable UUID roleId
    ) {

        permissionService.assignPermissionToRole(
            roleId,
            permissionId
        );

        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{permissionId}/roles/{roleId}")
    public ResponseEntity<Void> removePermissionFromRole(
        @PathVariable UUID permissionId,
        @PathVariable UUID roleId
    ) {

        permissionService.removePermissionFromRole(
            roleId,
            permissionId
        );

        return ResponseEntity.noContent().build();
    }
}
