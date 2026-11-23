
package com.resqnow.auth.service;

import com.resqnow.auth.dto.response.permission.PermissionDto;
import com.resqnow.auth.entity.Permission;
import com.resqnow.auth.entity.Role;
import com.resqnow.auth.exception.ResourceAlreadyExistsException;
import com.resqnow.auth.exception.ResourceNotFoundException;
import com.resqnow.auth.mapper.PermissionMapper;
import com.resqnow.auth.repository.PermissionRepository;
import com.resqnow.auth.repository.RoleRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PermissionService {

    private final PermissionRepository permissionRepository;
    private final RoleRepository roleRepository;

    @Transactional
    public PermissionDto createPermission(
        String name,
        String description
    ) {

        String normalizedName = normalizeName(name);

        if (permissionRepository.existsByName(normalizedName)) {
            throw new ResourceAlreadyExistsException(
                "A permission with this name already exists"
            );
        }

        Permission permission = Permission.builder()
            .name(normalizedName)
            .description(description)
            .build();

        return PermissionMapper.toDto(
            permissionRepository.save(permission)
        );
    }

    public PermissionDto getPermissionById(UUID permissionId) {

        Permission permission = findPermissionById(permissionId);

        return PermissionMapper.toDto(permission);
    }

    public List<PermissionDto> getAllPermissions() {

        return permissionRepository.findAll()
            .stream()
            .map(PermissionMapper::toDto)
            .toList();
    }

    @Transactional
    public PermissionDto updatePermission(
        UUID permissionId,
        String name,
        String description
    ) {

        Permission existingPermission =
            findPermissionById(permissionId);

        String normalizedName = normalizeName(name);

        permissionRepository.findByName(normalizedName)
            .filter(permission ->
                !permission.getId().equals(permissionId)
            )
            .ifPresent(permission -> {
                throw new ResourceAlreadyExistsException(
                    "A permission with this name already exists"
                );
            });

        Permission updatedPermission = Permission.builder()
            .id(existingPermission.getId())
            .name(normalizedName)
            .description(description)
            .build();

        return PermissionMapper.toDto(
            permissionRepository.save(updatedPermission)
        );
    }

    @Transactional
    public void deletePermission(UUID permissionId) {

        Permission permission = findPermissionById(permissionId);

        for (Role role : roleRepository.findAll()) {
            role.getPermissions().remove(permission);
        }

        permissionRepository.delete(permission);
    }

    @Transactional
    public void assignPermissionToRole(
        UUID roleId,
        UUID permissionId
    ) {

        Role role = findRoleById(roleId);

        Permission permission = findPermissionById(permissionId);

        role.getPermissions().add(permission);
    }

    @Transactional
    public void removePermissionFromRole(
        UUID roleId,
        UUID permissionId
    ) {

        Role role = findRoleById(roleId);

        Permission permission = findPermissionById(permissionId);

        role.getPermissions().remove(permission);
    }

    private Permission findPermissionById(UUID permissionId) {

        return permissionRepository.findById(permissionId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Permission not found"
            ));
    }

    private Role findRoleById(UUID roleId) {

        return roleRepository.findById(roleId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Role not found"
            ));
    }

    private String normalizeName(String name) {

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                "Permission name cannot be empty"
            );
        }

        return name.trim().toUpperCase();
    }
}
