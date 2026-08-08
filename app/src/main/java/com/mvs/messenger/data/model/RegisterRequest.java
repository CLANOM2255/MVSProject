package com.mvs.messenger.data.model;

public class RegisterRequest {

    private final String username;
    private final String displayName;
    private final String password;
    /** EC P-256 public key, Base64. Generated on the device before sign-up. */
    private final String publicKey;

    public RegisterRequest(String username, String displayName, String password, String publicKey) {
        this.username = username;
        this.displayName = displayName;
        this.password = password;
        this.publicKey = publicKey;
    }

    public String getUsername() { return username; }
    public String getDisplayName() { return displayName; }
    public String getPassword() { return password; }
    public String getPublicKey() { return publicKey; }
}
