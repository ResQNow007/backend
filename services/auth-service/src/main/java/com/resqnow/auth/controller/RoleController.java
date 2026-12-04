
package com.resqnow.auth.controller;

import com.resqnow.auth.dto.request.admin.CreateRoleRequest;
import com.resqnow.auth.dto.request.admin.UpdateRoleRequest;
import com.resqnow.auth.dto.response.role.RoleDto;

import com.resqnow.auth.service.RoleService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/roles")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class RoleController {

    private final RoleService roleService;

    @PostMapping
    public ResponseEntity<RoleDto> createRole(
        @Valid @RequestBody CreateRoleRequest request
    ) {

        RoleDto response = roleService.createRole(
            request.name(),
            request.description()
        );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    @GetMapping
    public ResponseEntity<List<RoleDto>> getAllRoles() {

        return ResponseEntity.ok(
            roleService.getAllRoles()
        );
    }

    @GetMapping("/{roleId}")
    public ResponseEntity<RoleDto> getRoleById(
        @PathVariable UUID roleId
    ) {

        return ResponseEntity.ok(
            roleService.getRoleById(roleId)
        );
    }

    @PutMapping("/{roleId}")
    public ResponseEntity<RoleDto> updateRole(
        @PathVariable UUID roleId,
        @Valid @RequestBody UpdateRoleRequest request
    ) {

        return ResponseEntity.ok(
            roleService.updateRole(
                roleId,
                request.name(),
                request.description()
            )
        );
    }

    @DeleteMapping("/{roleId}")
    public ResponseEntity<Void> deleteRole(
        @PathVariable UUID roleId
    ) {

        roleService.deleteRole(roleId);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{roleId}/users/{userId}")
    public ResponseEntity<Void> assignRoleToUser(
        @PathVariable UUID roleId,
        @PathVariable UUID userId
    ) {

        roleService.assignRoleToUser(userId, roleId);

        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{roleId}/users/{userId}")
    public ResponseEntity<Void> removeRoleFromUser(
        @PathVariable UUID roleId,
        @PathVariable UUID userId
    ) {

        roleService.removeRoleFromUser(userId, roleId);

        return ResponseEntity.noContent().build();
    }
}
