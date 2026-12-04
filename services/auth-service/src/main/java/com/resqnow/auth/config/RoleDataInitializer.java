package com.resqnow.auth.config;

import com.resqnow.auth.entity.Role;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.enums.AccountStatus;
import com.resqnow.auth.enums.AuthProvider;
import com.resqnow.auth.repository.RoleRepository;
import com.resqnow.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
@Slf4j
public class RoleDataInitializer implements CommandLineRunner {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${admin.default.email:admin@gmail.com}")
    private String defaultAdminEmail;

    @Value("${admin.default.password:12345678}")
    private String defaultAdminPassword;

    @Override
    @Transactional
    public void run(String... args) {
        ensureRoleExists("USER", "Default user role for rescue app");
        ensureRoleExists("ADMIN", "Administrator role");
        ensureRoleExists("RESPONDER", "Emergency responder role");

        ensureDefaultAdmin();
    }

    private void ensureRoleExists(String name, String description) {
        if (!roleRepository.existsByName(name)) {
            Role role = Role.builder()
                .name(name)
                .description(description)
                .build();
            roleRepository.save(role);
            log.info("Initialized default role: {}", name);
        }
    }

    private void ensureDefaultAdmin() {
        if (defaultAdminEmail == null || defaultAdminEmail.isBlank()) {
            return;
        }

        String email = defaultAdminEmail.trim().toLowerCase();
        Role adminRole = roleRepository.findByName("ADMIN").orElse(null);
        Role userRole = roleRepository.findByName("USER").orElse(null);

        Optional<User> existingUserOpt = userRepository.findByEmail(email);

        if (existingUserOpt.isEmpty()) {
            Set<Role> roles = new HashSet<>();
            if (adminRole != null) {
                roles.add(adminRole);
            }
            if (userRole != null) {
                roles.add(userRole);
            }

            User adminUser = User.builder()
                .fullName("System Admin")
                .email(email)
                .phoneNumber("+33100000000")
                .passwordHash(passwordEncoder.encode(defaultAdminPassword))
                .accountStatus(AccountStatus.ACTIVE)
                .authProvider(AuthProvider.EMAIL_PASSWORD)
                .emailVerified(true)
                .roles(roles)
                .build();

            userRepository.save(adminUser);
            log.info("Initialized default admin user with email: {}", email);
        } else {
            User existingUser = existingUserOpt.get();
            boolean updated = false;

            if (adminRole != null && existingUser.getRoles().stream().noneMatch(r -> "ADMIN".equalsIgnoreCase(r.getName()))) {
                existingUser.getRoles().add(adminRole);
                updated = true;
            }

            if (updated) {
                userRepository.save(existingUser);
                log.info("Assigned ADMIN role to existing user with email: {}", email);
            }
        }
    }
}
