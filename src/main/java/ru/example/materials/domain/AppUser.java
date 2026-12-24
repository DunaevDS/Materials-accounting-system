package ru.example.materials.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Set;

/**
 * Пользователь для аутентификации.
 */
@Entity
@Table(name = "app_users")
public class AppUser {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "id")
    private Long id;
    @Column(name = "username", nullable = false, length = 64)
    private String username;
    @Column(name = "password_hash", nullable = false, length = 128)
    private String passwordHash;
    @Column(name = "enabled", nullable = false)
    private boolean enabled;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "app_user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false, length = 32)
    private Set<String> roles;

    protected AppUser() {}

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isEnabled() { return enabled; }
    public Instant getCreatedAt() { return createdAt; }
    public Set<String> getRoles() { return Set.copyOf(roles); }
}
