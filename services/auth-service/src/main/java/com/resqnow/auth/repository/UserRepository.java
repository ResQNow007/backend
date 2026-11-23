package com.resqnow.auth.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.enums.*;

public interface UserRepository extends JpaRepository<User, UUID>{

    Optional<User> findByEmail(String email);
    
    boolean existsByEmail(String email);

    Optional<User> findByAuthProviderAndProviderUserId(
        AuthProvider authProvider,
        String providerUserId
    );

}
