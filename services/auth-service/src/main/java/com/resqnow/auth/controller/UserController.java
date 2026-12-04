package com.resqnow.auth.controller;

import com.resqnow.auth.dto.response.user.UserPrivateDto;
import com.resqnow.auth.service.UserService;

import lombok.RequiredArgsConstructor;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public UserPrivateDto getCurrentUser(
        @AuthenticationPrincipal UUID userId
    ) {

        return userService.getUserById(userId);
    }

    @GetMapping("/{userId}")
    @PreAuthorize("#userId.equals(authentication.principal) or hasRole('ADMIN')")
    public UserPrivateDto getUserById(
        @PathVariable UUID userId
    ) {

        return userService.getUserById(userId);
    }
}
