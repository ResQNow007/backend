package com.resqnow.auth.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.*;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import com.resqnow.auth.enums.*;



@Entity 
@Table(
    name = "users",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_user_provider_identity",
            columnNames = {"auth_provider", "provider_user_id"}
        )
    }
)@Getter @Setter  @Builder @NoArgsConstructor @AllArgsConstructor   
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column( name = "full_name", nullable=false, length = 150)
    private String fullName;

    @Column( name = "email" , nullable = false, length =  255)
    private String email;

    @Column( name = "phone_number" , length =  30)
    private String phoneNumber;


    @Enumerated(EnumType.STRING)
    @Column( name = "account_status", length = 30)
    private AccountStatus accountStatus;

    @Column( name = "password_hash"  , length = 255 )
    private String passwordHash;

    @Column(name = "suspended_until")
    private Instant suspendedUntil;

    @Column(name = "suspension_reason", length = 255)
    private String suspensionReason;

    @Column(name = "banned_at")
    private Instant bannedAt;

    @Column(name = "ban_reason", length = 255)
    private String banReason;

    @Enumerated(EnumType.STRING)
    @Column( name = "auth_provider" , nullable = false , updatable = false)
    private AuthProvider authProvider;

    @Column(name = "email_verified", nullable = false)
    @Builder.Default
    private boolean emailVerified = false;

    // id fourni par google / facebook
    @Column(name = "provider_user_id", length = 255)
    private String providerUserId;

    @CreationTimestamp 
    @Column( name = "created_at" , nullable = false , updatable = false)
    private Instant createdAt;

    @UpdateTimestamp 
    @Column( name = "updated_at", nullable = false )
    private Instant updatedAt;

    @ManyToMany(fetch=FetchType.LAZY)
    @JoinTable(
        name="user_roles",
        joinColumns=@JoinColumn(name="user_id"),
        inverseJoinColumns=@JoinColumn(name="role_id")
    )
    @Builder.Default
    private Set<Role> roles = new HashSet<>();
}
