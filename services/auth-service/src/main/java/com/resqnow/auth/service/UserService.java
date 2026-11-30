package com.resqnow.auth.service;

import com.resqnow.auth.dto.response.admin.AdminStatsDto;
import com.resqnow.auth.dto.response.user.UserAdminDto;
import com.resqnow.auth.dto.response.user.UserPrivateDto;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.exception.ResourceNotFoundException;
import com.resqnow.auth.mapper.UserMapper;
import com.resqnow.auth.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    public User getUserEntityById(UUID id) {

        return userRepository.findById(id)
            .orElseThrow(() ->
                new ResourceNotFoundException("User not found")
            );
    }

    public User getUserEntityByEmail(String email) {

        return userRepository.findByEmail(email)
            .orElseThrow(() ->
                new ResourceNotFoundException("User not found")
            );
    }

    public UserPrivateDto getUserById(UUID id) {

        User user = getUserEntityById(id);

        return UserMapper.toPrivateDto(user);
    }

    public boolean existsByEmail(String email) {

        return userRepository.existsByEmail(email);
    }

    public List<UserAdminDto> getAllUsers() {

        return userRepository.findAll().stream()
            .map(UserMapper::toAdminDto)
            .toList();
    }

    public AdminStatsDto getAdminStats() {

        List<User> users = userRepository.findAll();
        long totalUsers = users.size();
        long admins = users.stream()
            .filter(u -> u.getRoles().stream().anyMatch(r -> "ADMIN".equalsIgnoreCase(r.getName())))
            .count();
        long responders = users.stream()
            .filter(u -> u.getRoles().stream().anyMatch(r -> "RESPONDER".equalsIgnoreCase(r.getName())))
            .count();
        long regularUsers = users.stream()
            .filter(u -> u.getRoles().stream().anyMatch(r -> "USER".equalsIgnoreCase(r.getName())))
            .count();

        return new AdminStatsDto(totalUsers, regularUsers, responders, admins);
    }
}
