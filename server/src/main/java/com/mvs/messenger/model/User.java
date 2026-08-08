package com.mvs.messenger.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * A registered user.
 *
 * Only the public half of the encryption key pair is stored here.
 * The private key never leaves the device that generated it — that property
 * is what makes the end-to-end encryption meaningful rather than decorative.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String username;

    @Column(nullable = false, length = 64)
    private String displayName;

    /** BCrypt hash. The plaintext password is never stored or logged. */
    @Column(nullable = false)
    private String passwordHash;

    /** EC P-256 public key, X.509 encoded and Base64 wrapped. */
    @Column(columnDefinition = "TEXT")
    private String publicKey;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected User() {
        // required by JPA
    }

    public User(String username, String displayName, String passwordHash) {
        this.username = username;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getPublicKey() { return publicKey; }
    public void setPublicKey(String publicKey) { this.publicKey = publicKey; }
    public Instant getCreatedAt() { return createdAt; }
}
