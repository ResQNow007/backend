package com.resqnow.auth.repository;

import java.util.*;

import org.springframework.data.jpa.repository.JpaRepository;
import com.resqnow.auth.entity.Permission;

public interface PermissionRepository extends JpaRepository<Permission, UUID>{
    Optional<Permission> findByName(String name);
    boolean existsByName(String name);
}

