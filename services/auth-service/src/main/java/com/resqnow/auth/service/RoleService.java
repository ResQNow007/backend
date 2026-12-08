
package com.resqnow.auth.service;

import com.resqnow.auth.dto.response.role.RoleDto;
import com.resqnow.auth.dto.response.user.UserAdminDto;
import com.resqnow.auth.entity.Role;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.exception.ResourceAlreadyExistsException;
import com.resqnow.auth.exception.ResourceNotFoundException;
import com.resqnow.auth.exception.UnauthorizedOperationException;
import com.resqnow.auth.mapper.RoleMapper;
import com.resqnow.auth.mapper.UserMapper;
import com.resqnow.auth.repository.RoleRepository;
import com.resqnow.auth.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoleService {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final SessionService sessionService;

    @Transactional
    public RoleDto createRole(String name, String description) {

        String normalizedName = normalizeName(name);

        if (roleRepository.existsByName(normalizedName)) {
            throw new ResourceAlreadyExistsException(
                "A role with this name already exists"
            );
        }

        Role role = Role.builder()
            .name(normalizedName)
            .description(description)
            .build();

        return RoleMapper.toDto(roleRepository.save(role));
    }

    public RoleDto getRoleById(UUID roleId) {

        Role role = findRoleById(roleId);

        return RoleMapper.toDto(role);
    }

    public List<RoleDto> getAllRoles() {

        return roleRepository.findAll()
            .stream()
            .map(RoleMapper::toDto)
            .toList();
    }

    @Transactional
    public RoleDto updateRole(
        UUID roleId,
        String name,
        String description
    ) {

        Role existingRole = findRoleById(roleId);

        String normalizedName = normalizeName(name);

        roleRepository.findByName(normalizedName)
            .filter(role -> !role.getId().equals(roleId))
            .ifPresent(role -> {
                throw new ResourceAlreadyExistsException(
                    "A role with this name already exists"
                );
            });

        Role updatedRole = Role.builder()
            .id(existingRole.getId())
            .name(normalizedName)
            .description(description)
            .permissions(existingRole.getPermissions())
            .build();

        return RoleMapper.toDto(
            roleRepository.save(updatedRole)
        );
    }

    @Transactional
    public void deleteRole(UUID roleId) {

        Role role = findRoleById(roleId);

        for (User user : userRepository.findAll()) {
            user.getRoles().remove(role);
        }

        roleRepository.delete(role);
    }

    @Transactional
    public void assignRoleToUser(UUID userId, UUID roleId) {
        ensureNotSelfModification(userId);

        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "User not found"
            ));

        Role role = findRoleById(roleId);

        user.getRoles().add(role);
        userRepository.save(user);
        sessionService.revokeAllSessions(userId, "ROLES_UPDATED");
    }

    @Transactional
    public void removeRoleFromUser(UUID userId, UUID roleId) {
        ensureNotSelfModification(userId);

        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "User not found"
            ));

        Role role = findRoleById(roleId);

        user.getRoles().remove(role);
        userRepository.save(user);
        sessionService.revokeAllSessions(userId, "ROLES_UPDATED");
    }

    @Transactional
    public UserAdminDto updateUserRoles(UUID userId, Set<String> roleNames) {
        ensureNotSelfModification(userId);

        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "User not found"
            ));

        Set<Role> newRoles = new HashSet<>();
        if (roleNames != null) {
            for (String roleName : roleNames) {
                String normalized = normalizeName(roleName);
                Role role = roleRepository.findByName(normalized)
                    .orElseThrow(() -> new ResourceNotFoundException(
                        "Role not found: " + roleName
                    ));
                newRoles.add(role);
            }
        }

        user.setRoles(newRoles);
        User savedUser = userRepository.save(user);
        sessionService.revokeAllSessions(userId, "ROLES_UPDATED");

        return UserMapper.toAdminDto(savedUser);
    }

    private void ensureNotSelfModification(UUID targetUserId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UUID actorId) {
            if (actorId.equals(targetUserId)) {
                throw new UnauthorizedOperationException("Users cannot modify their own roles");
            }
        }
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
                "Role name cannot be empty"
            );
        }

        return name.trim().toUpperCase();
    }
}
